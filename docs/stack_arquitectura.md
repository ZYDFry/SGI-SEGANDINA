# Stack y arquitectura

Sistema Web Interno (no es app móvil nativa: se descartó por costo de smartphones). Los vigilantes reportan desde el navegador del celular o de la caseta; la gerencia usa el dashboard en escritorio.

## 1. Tecnologías

| Capa | Tecnología | Notas |
|---|---|---|
| Backend | Java 21, Spring Boot 4.1.2 | Initializr ya no ofrece 3.x (oct 2026); se usa la 4.x estable (Hibernate 7, Jackson 3). Maven Wrapper. |
| Persistencia | Spring Data JPA (Hibernate) + PostgreSQL | `ddl-auto=none`. Las tablas ya existen (ver `modelo_datos.sql`). |
| Seguridad | Spring Security + JWT HS256 (`spring-boot-starter-oauth2-resource-server`, Nimbus JOSE), BCrypt | Rol de BD `app_sgi` con privilegios mínimos. |
| Frontend | Next.js 16 (App Router), Tailwind CSS | Mobile-First en el formulario del vigilante. |
| Gráficos / HTTP | Chart.js (con `react-chartjs-2`), Axios | Barras por zona, anillo por tipo de evento. |
| Excel | Apache POI 5.5.1 (`poi-ooxml`) | RF-06. Archivos `.xlsx`. |
| PDF | OpenPDF 2.4.0 (`com.github.librepdf:openpdf`, paquete `com.lowagie.text`) | RF-06. Fork libre de iText 4 (LGPL/MPL). |
| Logging | Logback (viene con Spring Boot) | Config en `logback-spring.xml`. |
| Utilidades | Google Guava (opcional) | Solo si aporta (p. ej. `Preconditions`); el curso pide mostrar uso de librerías Java. |
| Base de datos | PostgreSQL en Supabase | Project Settings → Database para la cadena de conexión. |
| Despliegue | Vercel (frontend), Render o Railway (backend) | |

## 2. Arquitectura del backend

El curso exige MVC, DAO y SOLID. Cómo se materializan en una API REST:

- **Model**: entidades JPA (`@Entity`) y DTOs de entrada/salida.
- **View**: el frontend Next.js, consumiendo JSON (el contrato de la API es la "vista").
- **Controller**: `@RestController`, solo recibe, valida y delega. Sin lógica de negocio.
- **Service**: reglas de negocio (interfaz + implementación). Depende de interfaces DAO, no de implementaciones.
- **DAO**: paquete `dao` con interfaces Spring Data JPA (`extends JpaRepository`) más consultas `@Query` para el dashboard. Es la implementación del patrón DAO que se documenta en el informe.

SOLID en la práctica: servicios con una sola responsabilidad (S), servicios inyectados por interfaz (D), exportadores `ExportadorReporte` con implementaciones `ExcelExportador` y `PdfExportador` (O/L), interfaces pequeñas (I).

### Estructura de paquetes (base `com.segandina.sgi`)

```
backend/src/main/java/com/segandina/sgi/
  config/        SecurityConfig (JWT con el resource server de Spring Security, sin JwtFilter manual),
                 JwtProperties, CorsConfig, ErrorJsonHandlers
  controller/    AuthController, UsuarioController, IncidenciaController,
                 DashboardController, ReporteController, AuditoriaController, CatalogoController
  service/       interfaces + impl/
  dao/           RolDao, ZonaDao, TipoEventoDao, NivelGravedadDao, UsuarioDao, IncidenciaDao, AuditoriaDao,
                 IncidenciaEstadoDao
  model/         entidades JPA (Rol, Zona, TipoEvento, NivelGravedad, Usuario, Incidencia, Auditoria,
                 IncidenciaEstado) y enums de dominio (AccionAuditoria, EstadoAtencion, ResultadoResolucion)
  dto/           request/ y response/
  export/        ExportadorReporte, ExcelExportador, PdfExportador
  exception/     excepciones de dominio + @RestControllerAdvice
```

### Mapeo de tablas a JPA (puntos que suelen fallar)

- `SMALLSERIAL` → `Short` (rol, tipo_evento, nivel_gravedad). `SERIAL` → `Integer` (zona). `BIGSERIAL` → `Long`.
- `TIMESTAMPTZ` → `OffsetDateTime` o `Instant`.
- `JSONB` (`auditoria.detalle_cambio`) → `@JdbcTypeCode(SqlTypes.JSON)` sobre un `Map<String,Object>` o `String`.
- `CHAR(8)` (`usuario.dni`, `auditoria.dni_intentado`) → `String` con `@JdbcTypeCode(SqlTypes.CHAR)` y
  `@Column(length = 8)`. Sin `@JdbcTypeCode`, Hibernate trata el `String` como VARCHAR y `ddl-auto=validate`
  falla, porque PostgreSQL informa la columna como `bpchar` (`Types#CHAR`); `columnDefinition = "char(8)"` no lo evita.
- `TEXT` → `String` con `columnDefinition = "text"`. `BOOLEAN` → `Boolean`. Ambos pasan la validación sin anotaciones extra.
- `estado_activo` (`usuario`, `zona`, `tipo_evento`, `nivel_gravedad`) → `Boolean` inicializado en `TRUE` en Java,
  igual que el `DEFAULT TRUE` de la BD. Es la baja lógica: nada se borra. Los formularios listan con
  `findByEstadoActivoTrue()` en el DAO; la vista `v_despliegue_por_zona` ya excluye zonas inactivas.
- `incidencia.fecha_registro` y `auditoria.fecha_hora` tienen `DEFAULT now()`: mapear con `insertable = false, updatable = false` o dejar que la BD lo asigne.
- `Auditoria` es inmutable: sin setters, sin `update`/`delete` en `AuditoriaDao` (exponer solo `save` de nuevos registros y consultas).
- Tablas de solo inserción: `auditoria` e `incidencia_estado` (historial de estados del caso, RF-10). Se protegen en
  tres capas: en Java, la entidad lleva `@Immutable`, no tiene setters, sus columnas son `updatable = false` y el DAO
  extiende `Repository` (no `JpaRepository`) con solo `save` y consultas. En la BD, triggers bloquean UPDATE, DELETE y
  TRUNCATE (`fn_auditoria_inmutable`, `fn_solo_insercion`). Por último, `app_sgi` solo tiene `SELECT, INSERT`.
- Permisos por columna sobre `incidencia` (versión 1.3): `app_sgi` puede insertar `fecha_hora, descripcion,
  id_tipo_evento, id_nivel_gravedad, id_usuario, id_zona` y actualizar esas mismas sin `id_usuario`. Por eso la entidad
  mapea `fechaRegistro` y `estadoAtencion` con `insertable = false, updatable = false`, y el autor (`usuario`) con
  `updatable = false`. Si Hibernate escribiera otra columna, la BD respondería "permission denied".
- `incidencia.estado_atencion` es una copia del último cambio de `incidencia_estado`. La mantiene el trigger
  `fn_incidencia_estado_aplicar` (`SECURITY DEFINER`), que además rechaza un cambio cuyo estado anterior no sea el
  actual. Otro trigger inserta el estado inicial `REGISTRADA` al registrar la incidencia. En Java se mapea como enum
  `EstadoAtencion` (`@Enumerated(STRING)`, `@Generated`, sin setter) y se cambia insertando un `IncidenciaEstado`.
  Las transiciones permitidas están dos veces: en `EstadoAtencion.puedePasarA` y en el CHECK
  `chk_inc_estado_transicion`. `EstadoAtencionTest` verifica que ambas coinciden.
- Cambio de estado (RF-10): el servicio bloquea la fila con `IncidenciaDao.findParaGestion` (`@Lock(PESSIMISTIC_WRITE)`,
  `SELECT … FOR UPDATE`) e inserta el `IncidenciaEstado` con el estado actual como anterior; dos cambios simultáneos se
  aplican en serie. Como el UPDATE de `estado_atencion` lo hace el trigger, la entidad en memoria queda con el estado
  anterior: la respuesta se arma con el estado nuevo explícito. Si el trigger rechaza el cambio, el servicio responde
  400. La corrección por el autor también bloquea la fila y solo procede en REGISTRADA.
- Indicadores de gestión: `GestionEstadisticasDao` (fragmento de `IncidenciaDao`) usa SQL nativo portable a H2 sobre
  `incidencia_estado` e `incidencia`; medianas, promedio y tasa se calculan en Java. El volumen de incidencias (KPI,
  gráficos, carga, reportes) nunca depende del estado salvo que se pida el filtro `estado`.
- La vista `v_despliegue_por_zona` se consume con una proyección o consulta nativa (no es entidad editable). Desde la
  versión 1.4 cuenta a cada Vigilante activo en su zona efectiva y trae `vigilantes_en_cobertura`.
- Coberturas temporales (versión 1.4, `asignacion_temporal`): la zona efectiva de un Vigilante es la de su cobertura
  vigente (no cancelada, `desde <= ahora < hasta`, zona cubierta activa) o, si no tiene, `usuario.id_zona`. No hay
  procesos programados: la vigencia se evalúa en cada consulta (`AsignacionTemporalDao` en Java con el `Clock` de
  Lima, `now()` en la vista). Una fila no se borra: se cancela una vez. Tres capas, como en las tablas de solo
  inserción: en Java el DAO extiende `Repository` (sin `delete`) y la entidad mapea los datos con `updatable = false`
  y la cancelación con `insertable = false`; en la BD un trigger (`fn_asignacion_temporal_proteger`) impide DELETE,
  TRUNCATE y cambiar algo que no sea la cancelación, y la restricción `EXCLUDE USING gist` (extensión `btree_gist`)
  impide dos coberturas no canceladas del mismo vigilante que se crucen; por último `app_sgi` solo puede insertar los
  datos y actualizar `fecha_cancelacion` e `id_usuario_cancelacion`. El servicio valida el cruce antes de guardar y
  convierte el rechazo de la restricción (dos altas simultáneas) en 400.

## 3. Seguridad

- Contraseñas con BCrypt (`contrasena` guarda el hash, 255 caracteres).
- JWT con `id_usuario` y `rol`. Expiración propuesta: 8 horas (un turno). Secreto en variable de entorno `JWT_SECRET`.
- Contraseñas temporales: si `usuario.debe_cambiar_contrasena = true`, el token lleva el claim `cambioPendiente`
  y `SecurityConfig` no le da la autoridad de su rol, así que solo puede usar `PATCH /usuarios/me/contrasena` y
  `GET /auth/yo` (el resto → 403 "Debe cambiar su contraseña antes de continuar"). Por eso la regla final es
  `anyRequest().hasAnyRole(...)` y no `authenticated()`.
- Autorización por rol en cada endpoint (`@PreAuthorize` o reglas en `SecurityConfig`).
- El `id_usuario` de una incidencia o de un log de auditoría siempre sale del token, nunca del body.
- Rutas de incidencias, en este orden en `SecurityConfig` (gana la primera que coincide): `POST
  /api/incidencias/*/estados` (Administrador y Supervisor), `POST /api/incidencias` y `PUT /api/incidencias/*`
  (Administrador y Vigilante), `GET /api/incidencias/mias` (Administrador y Vigilante), `GET /api/incidencias/*` (los
  tres roles; que el Vigilante solo vea las suyas lo decide el servicio con 404) y `GET /api/incidencias/**`
  (Administrador y Supervisor).
- Mensaje de error de login genérico (no revelar si el DNI existe).
- CORS limitado al dominio del frontend: `CorsConfig` lee `cors.origenes-permitidos` (variable `CORS_ORIGENES`,
  lista separada por comas; por defecto `http://localhost:3000`). Sin credenciales: el token viaja en el header.

### JWT en el frontend

El frontend guarda `{ token, expiraEn, usuario }` en `localStorage` (clave `sgi.sesion`) y envía
`Authorization: Bearer <token>` en cada petición. Motivos:

- Frontend (Vercel) y API (Render/Railway) están en dominios distintos. Una cookie httpOnly la emitiría el dominio
  de la API, sería una cookie de terceros (Safari/iOS la bloquea, justo el celular del vigilante) y obligaría a
  reactivar CSRF en el backend. La API ya es un resource server sin estado que lee el header.
- `localStorage` (no `sessionStorage`) mantiene la sesión durante el turno aunque el vigilante cambie de app.

Mitigaciones: React escapa todo el contenido y no se usa `dangerouslySetInnerHTML`; el token dura 8 h; la sesión
se borra al cerrar sesión, al llegar a `expiraEn` y ante cualquier 401 de una petición con token; cabeceras
`X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy` y `Permissions-Policy` en `next.config.ts`.
La protección de rutas del frontend solo decide qué se muestra; la autorización real la hace la API por rol.

Variable del frontend: `NEXT_PUBLIC_API_URL` (URL base de la API, sin `/` final), en `frontend/.env.local`.
- BD (RNF-01), tres capas: triggers que bloquean UPDATE/DELETE/TRUNCATE en `auditoria`; RLS activo en todas las tablas; el backend conecta con `app_sgi` (sin UPDATE ni DELETE sobre `auditoria`).

### Conexión a Supabase

Variables de entorno (valores reales fuera de git):

```
DB_URL=jdbc:postgresql://<host>:<puerto>/postgres
DB_USER=app_sgi            # con el pooler de Supabase el usuario suele llevar sufijo: app_sgi.<project-ref>
DB_PASSWORD=
JWT_SECRET=
```

Verificar en Supabase (Project Settings → Database) cuál cadena corresponde: conexión directa o pooler. Si se usa el pooler en modo transacción, puede hacer falta `?prepareThreshold=0` en la URL de JDBC.

`application.properties` lee `${DB_URL}`, `${DB_USER}`, `${DB_PASSWORD}`, `${JWT_SECRET}`. Para desarrollo local, `application-local.properties` (ignorado por git) con perfil `local`.
También define `incidencias.plazo-edicion=15m` (plazo para que el autor corrija su incidencia, RF-03; se lee con `IncidenciaProperties`); el perfil `local` puede bajarlo, por ejemplo a `1m`, para probar el vencimiento.

## 4. API REST (propuesta inicial, ajustable)

Prefijo `/api`. Todo requiere JWT salvo el login.

| Método y ruta | Rol | RF |
|---|---|---|
| `POST /auth/login` | público | RF-01 |
| `GET /catalogos/zonas`, `/tipos-evento`, `/niveles-gravedad`, `/roles` | autenticado | RF-02/03 |
| `GET /catalogos/filtros` (zonas, tipos y niveles, incluidos los inactivos) | Administrador, Supervisor | RF-04/05 |
| `GET /usuarios`, `POST /usuarios`, `PUT /usuarios/{id}`, `PATCH /usuarios/{id}/estado`, `PATCH /usuarios/{id}/contrasena` | Administrador | RF-02 |
| `PATCH /usuarios/{id}/zona` (solo Vigilantes activos a una zona activa; regla declarada antes de `/usuarios/**`) | Administrador, Supervisor | RF-02/07 |
| `PATCH /usuarios/me/contrasena`, `GET /auth/yo` | autenticado (también con cambio de contraseña pendiente) | RF-01/02 |
| `POST /incidencias` | Vigilante, Administrador | RF-03 |
| `GET /incidencias?periodo&desde&hasta&idZona&idNivelGravedad&idTipoEvento&page&size` | Administrador, Supervisor | RF-04 |
| `GET /dashboard/kpis` (con el periodo anterior), `/dashboard/incidencias-por-zona`, `/dashboard/incidencias-por-tipo`, `/dashboard/incidencias-por-tiempo?agrupacion` (todos con los filtros de RF-04, sin paginación) | Administrador, Supervisor | RF-05 |
| `GET /dashboard/despliegue`, `/dashboard/carga-por-zona` (filtros de RF-04), `/dashboard/zonas/{idZona}`, `/dashboard/vigilantes?idZona&activo` | Administrador, Supervisor | RF-07 |
| `GET /asignaciones-temporales?idZona&idUsuario`, `POST /asignaciones-temporales`, `PATCH /asignaciones-temporales/{id}/cancelacion` (coberturas temporales; sin `DELETE`) | Administrador, Supervisor | RF-02/07 |
| `GET /reportes/excel?periodo&desde&hasta&idZona&idNivelGravedad&idTipoEvento` y `GET /reportes/pdf?...` (mismos filtros que RF-04, sin paginación; responden el archivo como adjunto) | Administrador, Supervisor | RF-06 |
| `GET /auditoria?periodo&desde&hasta&accion&idUsuario&q&page&size` (rango común sobre `fecha_hora`, `size` de 1 a 100) | Administrador | RF-08 |
| `GET /auditoria/acciones` (valor y etiqueta de cada acción, para el filtro) | Administrador | RF-08 |

Formato de error uniforme: `{ "timestamp", "status", "mensaje", "detalles": [] }`. Los 400 por query params indican el
campo en `detalles` (`"campo: motivo"`), también los del filtro de rango (`desde`, `hasta` o `periodo`).

## 5. Despliegue

- Frontend en Vercel; backend en Render o Railway (Dockerfile o build Maven); BD en Supabase.
- Variables de entorno configuradas en cada plataforma, no en el repositorio.
- Meta de disponibilidad: ver RNF-02 (99%; el Charter menciona 99.9%, pendiente de unificar).

## 6. Control de versiones

Ramas `main` / `develop` / `feature/*`. El historial de commits y los merges sirven como evidencia para el informe (Git/GitHub es criterio de la rúbrica).
