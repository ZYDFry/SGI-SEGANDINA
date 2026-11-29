-- =====================================================
-- SGI-SEGANDINA | Migración 1.2 → 1.3: gestión del caso (RF-10)
-- Agrega: estado_atencion (catálogo fijo), incidencia.estado_atencion (copia que mantiene un trigger),
--         incidencia_estado (historial de estados, solo inserción), vistas de análisis y permisos por columna.
-- Estados: REGISTRADA → EN_ATENCION → RESUELTA → CERRADA; reabrir lleva RESUELTA o CERRADA a EN_ATENCION.
-- Seguro para filas existentes: cada incidencia recibe su estado inicial con su fecha de registro y su autor.
--
-- Cómo ejecutarlo: en el SQL Editor de Supabase, como postgres, en este orden:
--   Parte 1 (respaldo), Parte 2 (migración) y Parte 3 (verificación).
-- La Parte 2 va dentro de una transacción: si algo falla, no se aplica nada y el respaldo queda intacto.
-- =====================================================


-- =====================================================
-- PARTE 1. RESPALDO PREVIO (transacción propia)
-- Esquema "respaldo": la API de Supabase solo expone public y graphql_public, así que no es accesible desde afuera.
-- La fecha del nombre es la del día de ejecución: cámbiala (en toda esta parte y en la Parte 3) si lo ejecutas otro día.
-- =====================================================
BEGIN;

CREATE SCHEMA IF NOT EXISTS respaldo;
REVOKE ALL ON SCHEMA respaldo FROM PUBLIC, anon, authenticated;

CREATE TABLE respaldo.incidencia_20261130 AS TABLE incidencia;
CREATE TABLE respaldo.auditoria_20261130  AS TABLE auditoria;

REVOKE ALL ON respaldo.incidencia_20261130, respaldo.auditoria_20261130 FROM PUBLIC, anon, authenticated, app_sgi;

COMMIT;

-- Conteos antes de migrar (anótalos: cada copia debe tener las mismas filas que su tabla)
SELECT (SELECT count(*) FROM incidencia)                    AS incidencia,
       (SELECT count(*) FROM respaldo.incidencia_20261130)  AS respaldo_incidencia,
       (SELECT count(*) FROM auditoria)                     AS auditoria,
       (SELECT count(*) FROM respaldo.auditoria_20261130)   AS respaldo_auditoria;


-- =====================================================
-- PARTE 2. MIGRACIÓN
-- =====================================================
BEGIN;

-- 1. Catálogo fijo de estados (lo refleja el enum EstadoAtencion del backend)
CREATE TABLE estado_atencion (
    codigo     VARCHAR(20) PRIMARY KEY,
    nombre     VARCHAR(30) NOT NULL UNIQUE,
    orden      SMALLINT    NOT NULL UNIQUE,
    pendiente  BOOLEAN     NOT NULL              -- TRUE = cuenta como pendiente de atención
);
INSERT INTO estado_atencion (codigo, nombre, orden, pendiente) VALUES
    ('REGISTRADA',  'Registrada',  1, TRUE),
    ('EN_ATENCION', 'En atención', 2, TRUE),
    ('RESUELTA',    'Resuelta',    3, FALSE),
    ('CERRADA',     'Cerrada',     4, FALSE);

-- 2. Estado actual en incidencia: copia que mantiene el trigger; la verdad está en incidencia_estado
ALTER TABLE incidencia
    ADD COLUMN estado_atencion VARCHAR(20) NOT NULL DEFAULT 'REGISTRADA',
    ADD CONSTRAINT fk_incidencia_estado_atencion FOREIGN KEY (estado_atencion)
        REFERENCES estado_atencion (codigo) ON UPDATE RESTRICT ON DELETE RESTRICT;

-- 3. Historial de estados (solo inserción). FK con ON UPDATE RESTRICT: un CASCADE intentaría un UPDATE prohibido.
CREATE TABLE incidencia_estado (
    id_incidencia_estado  BIGSERIAL PRIMARY KEY,
    id_incidencia         BIGINT      NOT NULL,
    estado_anterior       VARCHAR(20),                       -- NULL solo en el registro inicial
    estado_nuevo          VARCHAR(20) NOT NULL,
    resultado             VARCHAR(20),                       -- solo al resolver
    comentario            TEXT,                              -- obligatorio en toda transición; al reabrir, el motivo
    fecha_hora            TIMESTAMPTZ NOT NULL DEFAULT now(),
    id_usuario            BIGINT      NOT NULL,              -- quién hizo el cambio
    CONSTRAINT fk_inc_estado_incidencia FOREIGN KEY (id_incidencia)
        REFERENCES incidencia (id_incidencia) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_inc_estado_anterior FOREIGN KEY (estado_anterior)
        REFERENCES estado_atencion (codigo) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_inc_estado_nuevo FOREIGN KEY (estado_nuevo)
        REFERENCES estado_atencion (codigo) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_inc_estado_usuario FOREIGN KEY (id_usuario)
        REFERENCES usuario (id_usuario) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_inc_estado_inicial CHECK ((estado_anterior IS NULL) = (estado_nuevo = 'REGISTRADA')),
    -- Segunda capa de las transiciones (la primera es el enum EstadoAtencion de Java)
    CONSTRAINT chk_inc_estado_transicion CHECK (estado_anterior IS NULL OR (estado_anterior, estado_nuevo) IN (
        ('REGISTRADA','EN_ATENCION'), ('EN_ATENCION','RESUELTA'), ('RESUELTA','CERRADA'),
        ('RESUELTA','EN_ATENCION'), ('CERRADA','EN_ATENCION'))),
    CONSTRAINT chk_inc_estado_resultado CHECK ((estado_nuevo = 'RESUELTA') = (resultado IS NOT NULL)),
    CONSTRAINT chk_inc_estado_resultado_valor CHECK (
        resultado IS NULL OR resultado IN ('ATENDIDA', 'FALSA_ALARMA', 'DUPLICADA', 'DERIVADA')),
    CONSTRAINT chk_inc_estado_comentario_largo CHECK (comentario IS NULL OR char_length(comentario) <= 1000),
    CONSTRAINT chk_inc_estado_comentario_oblig CHECK (
        estado_anterior IS NULL OR char_length(btrim(coalesce(comentario, ''))) >= 10)
);

-- 4. Índices
CREATE INDEX idx_inc_estado_incidencia    ON incidencia_estado (id_incidencia, fecha_hora, id_incidencia_estado);
CREATE INDEX idx_inc_estado_nuevo_fecha   ON incidencia_estado (estado_nuevo, fecha_hora);
CREATE INDEX idx_incidencia_estado_actual ON incidencia (estado_atencion, fecha_hora DESC);
CREATE INDEX idx_incidencia_usuario_fecha ON incidencia (id_usuario, fecha_hora DESC);   -- "Mis incidencias"

-- 5. Solo inserción (función genérica; la de auditoria queda igual)
CREATE OR REPLACE FUNCTION fn_solo_insercion()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'La tabla % es solo insercion: operacion % no permitida', TG_TABLE_NAME, TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_inc_estado_no_modificar BEFORE UPDATE OR DELETE ON incidencia_estado
FOR EACH ROW EXECUTE FUNCTION fn_solo_insercion();
CREATE TRIGGER trg_inc_estado_no_truncar BEFORE TRUNCATE ON incidencia_estado
FOR EACH STATEMENT EXECUTE FUNCTION fn_solo_insercion();

-- 6. Cada cambio debe partir del estado actual; luego copia el nuevo estado a incidencia.
--    SECURITY DEFINER: app_sgi no tiene UPDATE sobre incidencia.estado_atencion.
CREATE OR REPLACE FUNCTION fn_incidencia_estado_aplicar()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
    v_actual VARCHAR(20);
BEGIN
    SELECT estado_atencion INTO v_actual FROM incidencia WHERE id_incidencia = NEW.id_incidencia FOR UPDATE;
    IF NEW.estado_anterior IS NULL THEN
        IF EXISTS (SELECT 1 FROM incidencia_estado WHERE id_incidencia = NEW.id_incidencia) THEN
            RAISE EXCEPTION 'La incidencia % ya tiene estado inicial', NEW.id_incidencia;
        END IF;
    ELSIF NEW.estado_anterior <> v_actual THEN
        RAISE EXCEPTION 'El estado anterior % no coincide con el actual % (incidencia %)',
            NEW.estado_anterior, v_actual, NEW.id_incidencia;
    END IF;
    UPDATE incidencia SET estado_atencion = NEW.estado_nuevo WHERE id_incidencia = NEW.id_incidencia;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_inc_estado_aplicar BEFORE INSERT ON incidencia_estado
FOR EACH ROW EXECUTE FUNCTION fn_incidencia_estado_aplicar();

-- 7. Estado inicial automático al registrar una incidencia
CREATE OR REPLACE FUNCTION fn_incidencia_estado_inicial()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
BEGIN
    INSERT INTO incidencia_estado (id_incidencia, estado_anterior, estado_nuevo, fecha_hora, id_usuario)
    VALUES (NEW.id_incidencia, NULL, 'REGISTRADA', NEW.fecha_registro, NEW.id_usuario);
    RETURN NULL;
END;
$$;
CREATE TRIGGER trg_incidencia_estado_inicial AFTER INSERT ON incidencia
FOR EACH ROW EXECUTE FUNCTION fn_incidencia_estado_inicial();

-- 8. Estado inicial de las incidencias existentes (con su fecha de registro y su autor)
INSERT INTO incidencia_estado (id_incidencia, estado_anterior, estado_nuevo, fecha_hora, id_usuario)
SELECT id_incidencia, NULL, 'REGISTRADA', fecha_registro, id_usuario FROM incidencia ORDER BY id_incidencia;

-- 9. Vistas de análisis (sin DNI ni nombres de personas)
CREATE OR REPLACE VIEW v_incidencia_estado_intervalo
WITH (security_invoker = true) AS
SELECT e.id_incidencia_estado,
       e.id_incidencia,
       e.estado_nuevo AS estado,
       ea.pendiente,
       e.resultado,
       e.fecha_hora AS valido_desde,
       LEAD(e.fecha_hora) OVER (PARTITION BY e.id_incidencia
                                ORDER BY e.fecha_hora, e.id_incidencia_estado) AS valido_hasta,
       e.id_usuario
FROM incidencia_estado e
JOIN estado_atencion ea ON ea.codigo = e.estado_nuevo;

CREATE OR REPLACE VIEW v_incidencia_analitica
WITH (security_invoker = true) AS
SELECT i.id_incidencia,
       i.fecha_hora                                                     AS fecha_ocurrencia,
       i.fecha_registro,
       (i.fecha_hora AT TIME ZONE 'America/Lima')::date                 AS dia_lima,
       EXTRACT(ISODOW FROM i.fecha_hora AT TIME ZONE 'America/Lima')::smallint AS dia_semana,
       EXTRACT(HOUR   FROM i.fecha_hora AT TIME ZONE 'America/Lima')::smallint AS hora_lima,
       i.id_zona, z.nombre_zona, z.departamento, z.provincia, z.distrito,
       i.id_tipo_evento, te.nombre_tipo_evento,
       i.id_nivel_gravedad, ng.nombre_nivel AS gravedad, ng.orden AS orden_gravedad,
       i.id_usuario                                                     AS id_registrador,
       i.estado_atencion                                                AS estado_actual,
       ea.pendiente                                                     AS pendiente_actual,
       t.fecha_primera_atencion,
       t.fecha_primera_resolucion, t.fecha_ultima_resolucion,
       t.fecha_ultimo_cierre,
       t.reaperturas, t.fecha_ultimo_cambio,
       round((EXTRACT(EPOCH FROM (i.fecha_registro - i.fecha_hora)) / 60)::numeric, 1)              AS minutos_hasta_registro,
       round((EXTRACT(EPOCH FROM (t.fecha_primera_atencion - i.fecha_registro)) / 3600)::numeric, 2)   AS horas_hasta_atencion,
       round((EXTRACT(EPOCH FROM (t.fecha_primera_resolucion - i.fecha_registro)) / 3600)::numeric, 2) AS horas_hasta_resolucion
FROM incidencia i
JOIN zona z             ON z.id_zona = i.id_zona
JOIN tipo_evento te     ON te.id_tipo_evento = i.id_tipo_evento
JOIN nivel_gravedad ng  ON ng.id_nivel_gravedad = i.id_nivel_gravedad
JOIN estado_atencion ea ON ea.codigo = i.estado_atencion
LEFT JOIN LATERAL (
    SELECT MIN(e.fecha_hora) FILTER (WHERE e.estado_nuevo = 'EN_ATENCION') AS fecha_primera_atencion,
           MIN(e.fecha_hora) FILTER (WHERE e.estado_nuevo = 'RESUELTA')    AS fecha_primera_resolucion,
           MAX(e.fecha_hora) FILTER (WHERE e.estado_nuevo = 'RESUELTA')    AS fecha_ultima_resolucion,
           MAX(e.fecha_hora) FILTER (WHERE e.estado_nuevo = 'CERRADA')     AS fecha_ultimo_cierre,
           COUNT(*)          FILTER (WHERE e.estado_nuevo = 'EN_ATENCION'
                                       AND e.estado_anterior IN ('RESUELTA', 'CERRADA')) AS reaperturas,
           MAX(e.fecha_hora)                                               AS fecha_ultimo_cambio
    FROM incidencia_estado e
    WHERE e.id_incidencia = i.id_incidencia
) t ON TRUE;

-- 10. RLS y permisos (mismo esquema que lo existente)
ALTER TABLE estado_atencion   ENABLE ROW LEVEL SECURITY;
ALTER TABLE incidencia_estado ENABLE ROW LEVEL SECURITY;

GRANT SELECT         ON estado_atencion   TO app_sgi;
GRANT SELECT, INSERT ON incidencia_estado TO app_sgi;               -- sin UPDATE ni DELETE
GRANT USAGE ON SEQUENCE incidencia_estado_id_incidencia_estado_seq TO app_sgi;  -- el GRANT de 1.2 solo cubrió las secuencias que ya existían
GRANT SELECT ON v_incidencia_analitica, v_incidencia_estado_intervalo TO app_sgi;

CREATE POLICY p_app_sel_estado_atencion   ON estado_atencion   FOR SELECT TO app_sgi USING (true);
CREATE POLICY p_app_sel_incidencia_estado ON incidencia_estado FOR SELECT TO app_sgi USING (true);
CREATE POLICY p_app_ins_incidencia_estado ON incidencia_estado FOR INSERT TO app_sgi WITH CHECK (true);

-- app_sgi ya no puede escribir estado_atencion, id_usuario (al actualizar) ni fecha_registro de incidencia
REVOKE INSERT, UPDATE ON incidencia FROM app_sgi;
GRANT INSERT (fecha_hora, descripcion, id_tipo_evento, id_nivel_gravedad, id_usuario, id_zona) ON incidencia TO app_sgi;
GRANT UPDATE (fecha_hora, descripcion, id_tipo_evento, id_nivel_gravedad, id_zona)             ON incidencia TO app_sgi;

-- La API pública de Supabase no debe ver lo nuevo
REVOKE ALL ON estado_atencion, incidencia_estado, v_incidencia_analitica, v_incidencia_estado_intervalo
    FROM anon, authenticated;

COMMIT;


-- =====================================================
-- PARTE 3. VERIFICACIÓN (después del COMMIT de la Parte 2)
-- =====================================================

-- Conteos: nada se perdió (esperado: true, true, true)
SELECT (SELECT count(*) FROM incidencia) = (SELECT count(*) FROM respaldo.incidencia_20261130) AS incidencia_igual,
       (SELECT count(*) FROM auditoria)  = (SELECT count(*) FROM respaldo.auditoria_20261130)  AS auditoria_igual,
       (SELECT count(*) FROM incidencia_estado) = (SELECT count(*) FROM incidencia)           AS un_estado_por_incidencia;

-- a) Toda incidencia tiene historial (esperado 0)
SELECT count(*) FROM incidencia i
WHERE NOT EXISTS (SELECT 1 FROM incidencia_estado e WHERE e.id_incidencia = i.id_incidencia);

-- b) La copia coincide con el último estado (esperado 0)
SELECT count(*) FROM incidencia i
JOIN LATERAL (SELECT estado_nuevo FROM incidencia_estado e WHERE e.id_incidencia = i.id_incidencia
              ORDER BY fecha_hora DESC, id_incidencia_estado DESC LIMIT 1) u ON TRUE
WHERE i.estado_atencion <> u.estado_nuevo;

-- c) Solo inserción (esperado: ERROR "La tabla incidencia_estado es solo insercion: operacion DELETE no permitida")
BEGIN;
DELETE FROM incidencia_estado WHERE id_incidencia_estado = (SELECT min(id_incidencia_estado) FROM incidencia_estado);
ROLLBACK;

-- d) Permisos por columna (esperado: true, false)
SELECT has_column_privilege('app_sgi', 'incidencia', 'descripcion', 'UPDATE'),
       has_column_privilege('app_sgi', 'incidencia', 'estado_atencion', 'UPDATE');
