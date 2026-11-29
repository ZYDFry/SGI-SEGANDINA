-- =====================================================
-- SGI-SEGANDINA | Migración 1.3 → 1.4: asignación temporal de vigilantes (coberturas, RF-02 y RF-07)
-- Agrega: asignacion_temporal (coberturas con vigencia [desde, hasta), se cancelan y nunca se borran),
--         extensión btree_gist (para impedir solapamientos del mismo vigilante), trigger de protección,
--         y la vista v_despliegue_por_zona cuenta a cada vigilante en su zona efectiva actual.
-- Solo agrega: no modifica ni borra filas existentes. La zona base (usuario.id_zona) y las incidencias no cambian.
-- Zona efectiva: la de la cobertura vigente (no cancelada, desde <= now() < hasta, zona cubierta activa);
--                si no hay, la zona base. La cobertura vence sola al pasar "hasta": no hay procesos programados.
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

CREATE TABLE respaldo.auditoria_20261201          AS TABLE auditoria;
-- Resultado actual de la vista y su definición, para comparar y, si hiciera falta, volver atrás
CREATE TABLE respaldo.despliegue_20261201         AS SELECT * FROM v_despliegue_por_zona;
CREATE TABLE respaldo.vista_despliegue_20261201   AS
    SELECT pg_get_viewdef('v_despliegue_por_zona'::regclass, true) AS definicion;

REVOKE ALL ON respaldo.auditoria_20261201, respaldo.despliegue_20261201, respaldo.vista_despliegue_20261201
    FROM PUBLIC, anon, authenticated, app_sgi;

COMMIT;

-- Conteos antes de migrar (anótalos: cada copia debe tener las mismas filas que su origen)
SELECT (SELECT count(*) FROM auditoria)                      AS auditoria,
       (SELECT count(*) FROM respaldo.auditoria_20261201)    AS respaldo_auditoria,
       (SELECT count(*) FROM v_despliegue_por_zona)          AS despliegue,
       (SELECT count(*) FROM respaldo.despliegue_20261201)   AS respaldo_despliegue;


-- =====================================================
-- PARTE 2. MIGRACIÓN
-- =====================================================
BEGIN;

-- 1. btree_gist: permite usar "=" sobre bigint dentro de una restricción EXCLUDE (en Supabase va en "extensions")
CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA extensions;

-- 2. Coberturas temporales. Vigencia [desde, hasta): a la hora "hasta" ya no está vigente.
--    FK con ON UPDATE RESTRICT: un CASCADE intentaría un UPDATE que el trigger prohíbe.
CREATE TABLE asignacion_temporal (
    id_asignacion_temporal  BIGSERIAL    PRIMARY KEY,
    id_usuario              BIGINT       NOT NULL,               -- Vigilante que cubre
    id_zona                 INTEGER      NOT NULL,               -- zona cubierta
    desde                   TIMESTAMPTZ  NOT NULL,
    hasta                   TIMESTAMPTZ  NOT NULL,
    motivo                  VARCHAR(300) NOT NULL,
    id_usuario_registro     BIGINT       NOT NULL,               -- quién la creó
    fecha_registro          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fecha_cancelacion       TIMESTAMPTZ,                         -- NULL mientras no se cancele
    id_usuario_cancelacion  BIGINT,                              -- quién la canceló
    CONSTRAINT fk_asig_temp_usuario FOREIGN KEY (id_usuario)
        REFERENCES usuario (id_usuario) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_asig_temp_zona FOREIGN KEY (id_zona)
        REFERENCES zona (id_zona) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_asig_temp_registro FOREIGN KEY (id_usuario_registro)
        REFERENCES usuario (id_usuario) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_asig_temp_cancelacion FOREIGN KEY (id_usuario_cancelacion)
        REFERENCES usuario (id_usuario) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_asig_temp_rango        CHECK (hasta > desde),
    CONSTRAINT chk_asig_temp_duracion     CHECK (hasta - desde <= INTERVAL '31 days'),
    CONSTRAINT chk_asig_temp_motivo       CHECK (char_length(btrim(motivo)) >= 10),
    CONSTRAINT chk_asig_temp_cancelacion  CHECK ((fecha_cancelacion IS NULL) = (id_usuario_cancelacion IS NULL)),
    -- Segunda capa contra solapamientos (la primera es el servicio Java): dos coberturas no canceladas del
    -- mismo vigilante no pueden cruzarse en el tiempo
    CONSTRAINT exc_asig_temp_solapada EXCLUDE USING gist (
        id_usuario WITH =,
        tstzrange(desde, hasta, '[)') WITH &&
    ) WHERE (fecha_cancelacion IS NULL)
);

-- 3. Índices: coberturas activas de una zona y de un vigilante
CREATE INDEX idx_asig_temp_zona    ON asignacion_temporal (id_zona, hasta) WHERE fecha_cancelacion IS NULL;
CREATE INDEX idx_asig_temp_usuario ON asignacion_temporal (id_usuario, desde);

-- 4. Una cobertura no se borra: se cancela una sola vez y solo cambian los datos de la cancelación
CREATE OR REPLACE FUNCTION fn_asignacion_temporal_proteger()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP IN ('DELETE', 'TRUNCATE') THEN
        RAISE EXCEPTION 'La tabla asignacion_temporal no admite %: una asignacion se cancela, no se borra', TG_OP;
    END IF;
    IF OLD.fecha_cancelacion IS NOT NULL THEN
        RAISE EXCEPTION 'La asignacion temporal % ya fue cancelada', OLD.id_asignacion_temporal;
    END IF;
    IF (NEW.id_asignacion_temporal, NEW.id_usuario, NEW.id_zona, NEW.desde, NEW.hasta, NEW.motivo,
        NEW.id_usuario_registro, NEW.fecha_registro)
       IS DISTINCT FROM
       (OLD.id_asignacion_temporal, OLD.id_usuario, OLD.id_zona, OLD.desde, OLD.hasta, OLD.motivo,
        OLD.id_usuario_registro, OLD.fecha_registro) THEN
        RAISE EXCEPTION 'En una asignacion temporal solo se registran los datos de la cancelacion';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_asig_temp_proteger BEFORE UPDATE OR DELETE ON asignacion_temporal
FOR EACH ROW EXECUTE FUNCTION fn_asignacion_temporal_proteger();
CREATE TRIGGER trg_asig_temp_no_truncar BEFORE TRUNCATE ON asignacion_temporal
FOR EACH STATEMENT EXECUTE FUNCTION fn_asignacion_temporal_proteger();

-- 5. Despliegue por zona: cada vigilante activo cuenta en su zona efectiva actual.
--    Mismas columnas que antes (vigilantes_activos ahora es por zona efectiva) y una nueva al final.
--    El EXCLUDE garantiza a lo sumo una cobertura vigente por vigilante, así que el LEFT JOIN no duplica filas.
CREATE OR REPLACE VIEW v_despliegue_por_zona
WITH (security_invoker = true) AS
WITH vigilante_efectivo AS (
    SELECT u.id_usuario,
           COALESCE(c.id_zona, u.id_zona) AS id_zona,
           (c.id_zona IS NOT NULL)        AS en_cobertura
    FROM usuario u
    LEFT JOIN asignacion_temporal c
           ON c.id_usuario = u.id_usuario
          AND c.fecha_cancelacion IS NULL
          AND c.desde <= now()
          AND c.hasta >  now()
          AND EXISTS (SELECT 1 FROM zona zc WHERE zc.id_zona = c.id_zona AND zc.estado_activo = TRUE)
    WHERE u.estado_activo = TRUE
      AND u.id_rol = (SELECT id_rol FROM rol WHERE nombre_rol = 'Vigilante')
)
SELECT z.id_zona,
       z.nombre_zona,
       COUNT(v.id_usuario)                            AS vigilantes_activos,
       COUNT(v.id_usuario) FILTER (WHERE v.en_cobertura) AS vigilantes_en_cobertura
FROM zona z
LEFT JOIN vigilante_efectivo v ON v.id_zona = z.id_zona
WHERE z.estado_activo = TRUE
GROUP BY z.id_zona, z.nombre_zona;

-- 6. RLS y permisos (mismo esquema que lo existente). app_sgi crea coberturas y solo escribe la cancelación.
ALTER TABLE asignacion_temporal ENABLE ROW LEVEL SECURITY;

GRANT SELECT ON asignacion_temporal TO app_sgi;
GRANT INSERT (id_usuario, id_zona, desde, hasta, motivo, id_usuario_registro) ON asignacion_temporal TO app_sgi;
GRANT UPDATE (fecha_cancelacion, id_usuario_cancelacion)                       ON asignacion_temporal TO app_sgi;
GRANT USAGE ON SEQUENCE asignacion_temporal_id_asignacion_temporal_seq TO app_sgi;   -- sin DELETE

CREATE POLICY p_app_sel_asignacion_temporal ON asignacion_temporal FOR SELECT TO app_sgi USING (true);
CREATE POLICY p_app_ins_asignacion_temporal ON asignacion_temporal FOR INSERT TO app_sgi WITH CHECK (true);
CREATE POLICY p_app_upd_asignacion_temporal ON asignacion_temporal FOR UPDATE TO app_sgi USING (true) WITH CHECK (true);

-- La vista se recreó: se confirma su permiso
GRANT SELECT ON v_despliegue_por_zona TO app_sgi;

-- La API pública de Supabase no debe ver lo nuevo
REVOKE ALL ON asignacion_temporal FROM anon, authenticated;

COMMIT;


-- =====================================================
-- PARTE 3. VERIFICACIÓN (después del COMMIT de la Parte 2)
-- =====================================================

-- Conteos: nada se perdió (esperado: true, true, 0)
SELECT (SELECT count(*) FROM auditoria) = (SELECT count(*) FROM respaldo.auditoria_20261201) AS auditoria_igual,
       (SELECT count(*) FROM v_despliegue_por_zona) = (SELECT count(*) FROM respaldo.despliegue_20261201) AS zonas_iguales,
       (SELECT count(*) FROM asignacion_temporal) AS asignaciones;

-- a) Sin coberturas, el despliegue es el mismo que antes (esperado 0 filas)
SELECT id_zona, nombre_zona, vigilantes_activos FROM v_despliegue_por_zona
EXCEPT
SELECT id_zona, nombre_zona, vigilantes_activos FROM respaldo.despliegue_20261201;

-- b) Solapamiento (esperado: ERROR de la restricción exc_asig_temp_solapada). Usa un vigilante y una zona
--    cualquiera y deshace todo con ROLLBACK.
BEGIN;
INSERT INTO asignacion_temporal (id_usuario, id_zona, desde, hasta, motivo, id_usuario_registro)
SELECT u.id_usuario, z.id_zona, now() + INTERVAL '1 day', now() + INTERVAL '3 days', 'Prueba de verificacion', u.id_usuario
FROM usuario u, zona z WHERE u.id_rol = (SELECT id_rol FROM rol WHERE nombre_rol = 'Vigilante')
ORDER BY u.id_usuario, z.id_zona LIMIT 1;
INSERT INTO asignacion_temporal (id_usuario, id_zona, desde, hasta, motivo, id_usuario_registro)
SELECT u.id_usuario, z.id_zona, now() + INTERVAL '2 days', now() + INTERVAL '4 days', 'Prueba de verificacion', u.id_usuario
FROM usuario u, zona z WHERE u.id_rol = (SELECT id_rol FROM rol WHERE nombre_rol = 'Vigilante')
ORDER BY u.id_usuario, z.id_zona LIMIT 1;
ROLLBACK;

-- c) Sin borrado (esperado: ERROR "La tabla asignacion_temporal no admite DELETE: ..."). Sin filas no hay nada
--    que borrar por fila, así que se prueba con TRUNCATE (esperado: ERROR "... no admite TRUNCATE ...").
BEGIN;
TRUNCATE asignacion_temporal;
ROLLBACK;

-- d) Permisos por columna (esperado: true, true, false, false)
SELECT has_column_privilege('app_sgi', 'asignacion_temporal', 'fecha_cancelacion', 'UPDATE') AS cancela,
       has_column_privilege('app_sgi', 'asignacion_temporal', 'motivo', 'INSERT')            AS crea,
       has_column_privilege('app_sgi', 'asignacion_temporal', 'hasta', 'UPDATE')             AS cambia_hasta,
       has_table_privilege('app_sgi', 'asignacion_temporal', 'DELETE')                       AS borra;
