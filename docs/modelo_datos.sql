-- =====================================================
-- SGI-SEGANDINA | Seguridad Andina S.A.C.
-- Script de creación de base de datos - Versión 1.3
-- Motor: PostgreSQL (Supabase) - ejecutar en SQL Editor
-- 9 tablas: rol, zona, tipo_evento, nivel_gravedad, estado_atencion,
--           usuario, incidencia, incidencia_estado, auditoria
-- Para pasar una base 1.2 existente a 1.3: docs/migraciones/v1.3_gestion_casos.sql
-- =====================================================

-- 1. ROL
CREATE TABLE rol (
    id_rol      SMALLSERIAL PRIMARY KEY,
    nombre_rol  VARCHAR(30) NOT NULL UNIQUE
);

-- 2. ZONA
CREATE TABLE zona (
    id_zona      SERIAL PRIMARY KEY,
    nombre_zona    VARCHAR(80) NOT NULL UNIQUE,
    departamento   VARCHAR(50) NOT NULL,
    provincia      VARCHAR(50) NOT NULL,
    distrito       VARCHAR(80) NOT NULL,
    referencia     VARCHAR(150),                       -- opcional: dirección o punto de referencia
    descripcion    TEXT,
    estado_activo  BOOLEAN NOT NULL DEFAULT TRUE    -- baja lógica
);

-- 3. TIPO_EVENTO (catálogo)
CREATE TABLE tipo_evento (
    id_tipo_evento      SMALLSERIAL PRIMARY KEY,
    nombre_tipo_evento  VARCHAR(30) NOT NULL UNIQUE,
    estado_activo       BOOLEAN NOT NULL DEFAULT TRUE    -- baja lógica
);

-- 4. NIVEL_GRAVEDAD (catálogo)
CREATE TABLE nivel_gravedad (
    id_nivel_gravedad  SMALLSERIAL PRIMARY KEY,
    nombre_nivel       VARCHAR(20) NOT NULL UNIQUE,
    orden              SMALLINT NOT NULL UNIQUE,         -- 1 = menos grave
    estado_activo      BOOLEAN NOT NULL DEFAULT TRUE     -- baja lógica
);

-- 4b. ESTADO_ATENCION (catálogo fijo de la gestión del caso, RF-10; lo refleja el enum EstadoAtencion)
CREATE TABLE estado_atencion (
    codigo     VARCHAR(20) PRIMARY KEY,
    nombre     VARCHAR(30) NOT NULL UNIQUE,
    orden      SMALLINT    NOT NULL UNIQUE,
    pendiente  BOOLEAN     NOT NULL              -- TRUE = cuenta como pendiente de atención
);

-- 5. USUARIO
CREATE TABLE usuario (
    id_usuario       BIGSERIAL PRIMARY KEY,
    dni              CHAR(8) NOT NULL UNIQUE,
    nombres          VARCHAR(80) NOT NULL,
    apellido_paterno VARCHAR(50) NOT NULL,
    apellido_materno VARCHAR(50),                    -- opcional: hay personas con un solo apellido
    contrasena       VARCHAR(255) NOT NULL,          -- hash BCrypt
    estado_activo    BOOLEAN NOT NULL DEFAULT TRUE,
    debe_cambiar_contrasena BOOLEAN NOT NULL DEFAULT FALSE,  -- contraseña temporal asignada por el Administrador
    id_rol           SMALLINT NOT NULL,
    id_zona          INTEGER,
    CONSTRAINT chk_usuario_dni CHECK (dni ~ '^[0-9]{8}$'),
    CONSTRAINT fk_usuario_rol FOREIGN KEY (id_rol)
        REFERENCES rol (id_rol) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_usuario_zona FOREIGN KEY (id_zona)
        REFERENCES zona (id_zona) ON UPDATE CASCADE ON DELETE SET NULL
);

-- 6. INCIDENCIA
CREATE TABLE incidencia (
    id_incidencia      BIGSERIAL PRIMARY KEY,
    fecha_hora         TIMESTAMPTZ NOT NULL,                 -- cuándo ocurrió
    fecha_registro     TIMESTAMPTZ NOT NULL DEFAULT now(),   -- cuándo se registró
    descripcion        TEXT NOT NULL,
    id_tipo_evento     SMALLINT NOT NULL,
    id_nivel_gravedad  SMALLINT NOT NULL,
    id_usuario         BIGINT NOT NULL,
    id_zona            INTEGER NOT NULL,
    estado_atencion    VARCHAR(20) NOT NULL DEFAULT 'REGISTRADA',  -- copia del último estado; la mantiene un trigger
    CONSTRAINT fk_incidencia_tipo FOREIGN KEY (id_tipo_evento)
        REFERENCES tipo_evento (id_tipo_evento) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_incidencia_gravedad FOREIGN KEY (id_nivel_gravedad)
        REFERENCES nivel_gravedad (id_nivel_gravedad) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_incidencia_usuario FOREIGN KEY (id_usuario)
        REFERENCES usuario (id_usuario) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_incidencia_zona FOREIGN KEY (id_zona)
        REFERENCES zona (id_zona) ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_incidencia_estado_atencion FOREIGN KEY (estado_atencion)
        REFERENCES estado_atencion (codigo) ON UPDATE RESTRICT ON DELETE RESTRICT
);

-- 6b. INCIDENCIA_ESTADO (historial de estados del caso, RF-10; solo inserción)
-- FK con ON UPDATE RESTRICT: un CASCADE intentaría un UPDATE prohibido.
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

-- 7. AUDITORIA
CREATE TABLE auditoria (
    id_auditoria      BIGSERIAL PRIMARY KEY,
    accion_realizada  VARCHAR(60) NOT NULL,
    detalle_cambio    JSONB,
    fecha_hora        TIMESTAMPTZ NOT NULL DEFAULT now(),
    dni_intentado     CHAR(8),
    id_usuario        BIGINT,                             -- NULL si el usuario no existe
    CONSTRAINT fk_auditoria_usuario FOREIGN KEY (id_usuario)
        REFERENCES usuario (id_usuario) ON UPDATE CASCADE ON DELETE RESTRICT
);

-- =====================================================
-- ÍNDICES (Dashboard, RF-07 y búsqueda de zonas RF-09)
-- =====================================================
CREATE INDEX idx_zona_ubicacion     ON zona (departamento, provincia, distrito);
CREATE INDEX idx_usuario_zona       ON usuario (id_zona) WHERE estado_activo;
CREATE INDEX idx_incidencia_fecha   ON incidencia (fecha_hora DESC);
CREATE INDEX idx_incidencia_zona    ON incidencia (id_zona, fecha_hora DESC);
CREATE INDEX idx_incidencia_usuario ON incidencia (id_usuario);
CREATE INDEX idx_incidencia_tipo    ON incidencia (id_tipo_evento);
CREATE INDEX idx_incidencia_nivel   ON incidencia (id_nivel_gravedad);
CREATE INDEX idx_auditoria_usuario  ON auditoria (id_usuario, fecha_hora DESC);
CREATE INDEX idx_auditoria_fecha    ON auditoria (fecha_hora DESC);
CREATE INDEX idx_inc_estado_incidencia    ON incidencia_estado (id_incidencia, fecha_hora, id_incidencia_estado);
CREATE INDEX idx_inc_estado_nuevo_fecha   ON incidencia_estado (estado_nuevo, fecha_hora);
CREATE INDEX idx_incidencia_estado_actual ON incidencia (estado_atencion, fecha_hora DESC);
CREATE INDEX idx_incidencia_usuario_fecha ON incidencia (id_usuario, fecha_hora DESC);   -- "Mis incidencias"

-- =====================================================
-- RNF-01: AUDITORÍA INMUTABLE (capa 1: triggers)
-- =====================================================
CREATE OR REPLACE FUNCTION fn_auditoria_inmutable()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'La tabla auditoria es inmutable: operacion % no permitida', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_auditoria_no_modificar
BEFORE UPDATE OR DELETE ON auditoria
FOR EACH ROW EXECUTE FUNCTION fn_auditoria_inmutable();

CREATE TRIGGER trg_auditoria_no_truncar
BEFORE TRUNCATE ON auditoria
FOR EACH STATEMENT EXECUTE FUNCTION fn_auditoria_inmutable();

-- =====================================================
-- RNF-01: HISTORIAL DE ESTADOS SOLO INSERCIÓN (RF-10)
-- =====================================================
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

-- Cada cambio debe partir del estado actual; luego copia el nuevo estado a incidencia.
-- SECURITY DEFINER: app_sgi no tiene UPDATE sobre incidencia.estado_atencion.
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

-- Estado inicial automático al registrar una incidencia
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

-- =====================================================
-- RF-07: VIGILANTES ACTIVOS POR ZONA (solo zonas activas)
-- security_invoker: la vista respeta el RLS de las tablas base
-- =====================================================
CREATE OR REPLACE VIEW v_despliegue_por_zona
WITH (security_invoker = true) AS
SELECT z.id_zona,
       z.nombre_zona,
       COUNT(u.id_usuario) AS vigilantes_activos
FROM zona z
LEFT JOIN usuario u
       ON u.id_zona = z.id_zona
      AND u.estado_activo = TRUE
      AND u.id_rol = (SELECT id_rol FROM rol WHERE nombre_rol = 'Vigilante')
WHERE z.estado_activo = TRUE
GROUP BY z.id_zona, z.nombre_zona;

-- =====================================================
-- RF-10: VISTAS DE ANÁLISIS DE LA GESTIÓN DEL CASO (sin DNI ni nombres de personas)
-- =====================================================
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

-- =====================================================
-- DATOS SEMILLA (catálogos)
-- =====================================================
INSERT INTO rol (nombre_rol) VALUES ('Administrador'), ('Supervisor'), ('Vigilante');

INSERT INTO tipo_evento (nombre_tipo_evento)
VALUES ('Robo'), ('Accidente'), ('Alerta'), ('Otro');

INSERT INTO nivel_gravedad (nombre_nivel, orden)
VALUES ('Baja', 1), ('Media', 2), ('Alta', 3), ('Crítica', 4);

INSERT INTO estado_atencion (codigo, nombre, orden, pendiente) VALUES
    ('REGISTRADA',  'Registrada',  1, TRUE),
    ('EN_ATENCION', 'En atención', 2, TRUE),
    ('RESUELTA',    'Resuelta',    3, FALSE),
    ('CERRADA',     'Cerrada',     4, FALSE);

-- =====================================================
-- SUPABASE: RLS (bloquea la API pública de Supabase)
-- =====================================================
ALTER TABLE rol            ENABLE ROW LEVEL SECURITY;
ALTER TABLE zona           ENABLE ROW LEVEL SECURITY;
ALTER TABLE tipo_evento    ENABLE ROW LEVEL SECURITY;
ALTER TABLE nivel_gravedad ENABLE ROW LEVEL SECURITY;
ALTER TABLE usuario        ENABLE ROW LEVEL SECURITY;
ALTER TABLE incidencia     ENABLE ROW LEVEL SECURITY;
ALTER TABLE auditoria      ENABLE ROW LEVEL SECURITY;
ALTER TABLE estado_atencion   ENABLE ROW LEVEL SECURITY;
ALTER TABLE incidencia_estado ENABLE ROW LEVEL SECURITY;

-- =====================================================
-- RNF-01 (capa 2): ROL DE APLICACIÓN CON PRIVILEGIOS MÍNIMOS
-- Spring Boot debe conectarse con este rol, no con 'postgres'.
-- Cambia la contraseña antes de ejecutar.
-- =====================================================
CREATE ROLE app_sgi LOGIN PASSWORD 'CAMBIAR_ESTA_CLAVE';

GRANT USAGE ON SCHEMA public TO app_sgi;
GRANT SELECT, INSERT, UPDATE ON rol, zona, tipo_evento, nivel_gravedad, usuario TO app_sgi;
-- incidencia: permisos por columna. app_sgi no escribe estado_atencion (lo pone el trigger) ni fecha_registro
-- (DEFAULT now()), y no cambia id_usuario (el autor) al actualizar.
GRANT SELECT ON incidencia TO app_sgi;
GRANT INSERT (fecha_hora, descripcion, id_tipo_evento, id_nivel_gravedad, id_usuario, id_zona) ON incidencia TO app_sgi;
GRANT UPDATE (fecha_hora, descripcion, id_tipo_evento, id_nivel_gravedad, id_zona)             ON incidencia TO app_sgi;
GRANT SELECT, INSERT ON auditoria TO app_sgi;      -- sin UPDATE ni DELETE
GRANT SELECT ON estado_atencion TO app_sgi;
GRANT SELECT, INSERT ON incidencia_estado TO app_sgi;   -- sin UPDATE ni DELETE
GRANT SELECT ON v_despliegue_por_zona, v_incidencia_analitica, v_incidencia_estado_intervalo TO app_sgi;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO app_sgi;

-- Con RLS activo, el rol necesita políticas para operar
CREATE POLICY p_app_all_rol            ON rol            FOR ALL TO app_sgi USING (true) WITH CHECK (true);
CREATE POLICY p_app_all_zona           ON zona           FOR ALL TO app_sgi USING (true) WITH CHECK (true);
CREATE POLICY p_app_all_tipo_evento    ON tipo_evento    FOR ALL TO app_sgi USING (true) WITH CHECK (true);
CREATE POLICY p_app_all_nivel_gravedad ON nivel_gravedad FOR ALL TO app_sgi USING (true) WITH CHECK (true);
CREATE POLICY p_app_all_usuario        ON usuario        FOR ALL TO app_sgi USING (true) WITH CHECK (true);
CREATE POLICY p_app_all_incidencia     ON incidencia     FOR ALL TO app_sgi USING (true) WITH CHECK (true);
CREATE POLICY p_app_sel_auditoria      ON auditoria      FOR SELECT TO app_sgi USING (true);
CREATE POLICY p_app_ins_auditoria      ON auditoria      FOR INSERT TO app_sgi WITH CHECK (true);
CREATE POLICY p_app_sel_estado_atencion   ON estado_atencion   FOR SELECT TO app_sgi USING (true);
CREATE POLICY p_app_sel_incidencia_estado ON incidencia_estado FOR SELECT TO app_sgi USING (true);
CREATE POLICY p_app_ins_incidencia_estado ON incidencia_estado FOR INSERT TO app_sgi WITH CHECK (true);

-- La API pública de Supabase no debe ver las tablas ni las vistas de la gestión del caso
REVOKE ALL ON estado_atencion, incidencia_estado, v_incidencia_analitica, v_incidencia_estado_intervalo
    FROM anon, authenticated;
