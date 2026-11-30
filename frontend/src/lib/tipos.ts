// Tipos de los DTO que expone la API del backend (mismos nombres de campo que los records de Java).

export type Rol = "Administrador" | "Supervisor" | "Vigilante";

export interface Usuario {
  idUsuario: number;
  dni: string;
  nombres: string;
  apellidoPaterno: string;
  apellidoMaterno: string | null;
  rol: Rol;
  idZona: number | null;
  /** true si tiene una contraseña temporal: solo puede cambiarla hasta volver a iniciar sesión. */
  debeCambiarContrasena: boolean;
  /** Cobertura temporal vigente (RF-07); `null` si está en su zona asignada o no es Vigilante. */
  cobertura?: Cobertura | null;
}

/** Cobertura temporal vigente de un Vigilante: zona que cubre ahora y hasta cuándo (RF-07). */
export interface Cobertura {
  idAsignacion: number;
  idZona: number;
  nombreZona: string;
  /** Fin de la vigencia (ISO 8601, exclusivo). */
  hasta: string;
}

/** Situación de una cobertura temporal en el momento de la consulta. */
export type EstadoAsignacion = "PROGRAMADA" | "VIGENTE" | "VENCIDA" | "CANCELADA";

/** Cobertura temporal (`/api/asignaciones-temporales`, RF-07); sin DNI ni contraseña. */
export interface AsignacionTemporal {
  idAsignacion: number;
  idUsuario: number;
  nombreVigilante: string;
  idZonaBase: number | null;
  nombreZonaBase: string | null;
  idZona: number;
  nombreZona: string;
  desde: string;
  hasta: string;
  motivo: string;
  estado: EstadoAsignacion;
  registradoPor: string;
  fechaRegistro: string | null;
  fechaCancelacion: string | null;
}

/** Cuerpo de `POST /api/asignaciones-temporales`; las fechas en ISO 8601 con offset. */
export interface AsignacionTemporalRequest {
  idUsuario: number;
  idZona: number;
  desde: string;
  hasta: string;
  motivo: string;
}

export interface LoginResponse {
  token: string;
  tipo: string;
  expiraEn: string;
  usuario: Usuario;
}

export interface Zona {
  idZona: number;
  nombreZona: string;
  departamento: string;
  provincia: string;
  distrito: string;
  referencia: string | null;
  descripcion: string | null;
  estadoActivo: boolean;
}

export interface TipoEvento {
  idTipoEvento: number;
  nombreTipoEvento: string;
  estadoActivo: boolean;
}

export interface NivelGravedad {
  idNivelGravedad: number;
  nombreNivel: string;
  /** 1 = menos grave; define el color del selector. */
  orden: number;
  estadoActivo: boolean;
}

export interface IncidenciaRequest {
  idZona: number;
  idTipoEvento: number;
  idNivelGravedad: number;
  descripcion: string;
  /** ISO 8601 con offset; si se omite, el backend usa la hora actual. */
  fechaHora?: string;
}

export interface IncidenciaResponse {
  idIncidencia: number;
  fechaHora: string;
  descripcion: string;
  zona: Zona;
  tipoEvento: TipoEvento;
  nivelGravedad: NivelGravedad;
  idUsuario: number;
}

/** Formato uniforme de error de la API. */
export interface ErrorRespuesta {
  timestamp: string;
  status: number;
  mensaje: string;
  detalles: string[];
}

// ---------------------------------------------------------------------------------------------------------------
// Consultas: historial, dashboard, reportes y auditoría (RF-04 a RF-08)

/** Periodos del filtro de fechas común (enum `Periodo` del backend). */
export type Periodo = "HOY" | "ULTIMOS_7_DIAS" | "ULTIMOS_30_DIAS" | "MES_ACTUAL" | "ANIO_ACTUAL" | "PERSONALIZADO";

/** Tamaño de cada tramo de la serie por tiempo. */
export type Agrupacion = "DIA" | "SEMANA" | "MES";

/** Rango de fechas: `desde` y `hasta` (AAAA-MM-DD) solo con `PERSONALIZADO`. */
export interface FiltroPeriodo {
  periodo: Periodo;
  desde?: string;
  hasta?: string;
}

/** Filtros comunes del historial, el dashboard y los reportes. `null` = sin filtro. */
export interface FiltroIncidencias extends FiltroPeriodo {
  idZona: number | null;
  idNivelGravedad: number | null;
  idTipoEvento: number | null;
  /** Estado de atención **actual** del caso (RF-10). */
  estado: CodigoEstado | null;
}

// ---------------------------------------------------------------------------------------------------------------
// Gestión del caso (RF-10)

/** Códigos de la tabla fija `estado_atencion` (enum `EstadoAtencion` del backend), en el orden del flujo. */
export type CodigoEstado = "REGISTRADA" | "EN_ATENCION" | "RESUELTA" | "CERRADA";

/** Estado de atención de un caso (`EstadoAtencionResponse`). */
export interface EstadoAtencion {
  codigo: CodigoEstado;
  nombre: string;
  orden: number;
  /** `true` en REGISTRADA y EN_ATENCION. */
  pendiente: boolean;
}

/** Resultado de una resolución (`ATENDIDA`, `FALSA_ALARMA`, `DUPLICADA`, `DERIVADA`). */
export interface ResultadoResolucion {
  codigo: string;
  nombre: string;
}

/** Transición permitida desde el estado actual para quien consulta. */
export interface AccionCaso {
  estadoNuevo: EstadoAtencion;
  /** `true` si devuelve a EN_ATENCION un caso resuelto o cerrado: el comentario es el motivo. */
  esReapertura: boolean;
  /** `true` solo al resolver. */
  requiereResultado: boolean;
  resultados: ResultadoResolucion[];
}

/** Un cambio del historial de estados (sin DNI de quien lo hizo). */
export interface CambioEstado {
  fechaHora: string;
  usuario: { idUsuario: number; nombreCompleto: string };
  /** `null` en el registro inicial. */
  estadoAnterior: EstadoAtencion | null;
  estadoNuevo: EstadoAtencion;
  /** `null` en el registro inicial. */
  comentario: string | null;
  resultado: ResultadoResolucion | null;
}

/** Detalle del caso (`GET /api/incidencias/{id}` y respuesta de `POST /api/incidencias/{id}/estados`). */
export interface DetalleCaso {
  incidencia: IncidenciaHistorial;
  estadoAtencion: EstadoAtencion;
  /** Vacía para el Vigilante (no cambia estados). */
  accionesPermitidas: AccionCaso[];
  /** Del registro inicial al último cambio. */
  historialEstados: CambioEstado[];
}

/** Cuerpo de `POST /api/incidencias/{id}/estados`; `resultado` solo al pasar a RESUELTA. */
export interface TransicionEstadoRequest {
  estadoNuevo: CodigoEstado;
  comentario: string;
  resultado?: string;
}

/** Pendientes de un tramo de antigüedad. */
export interface TramoAntiguedad {
  tramo: "MENOS_24H" | "DE_1_A_3_DIAS" | "DE_3_A_7_DIAS" | "MAS_7_DIAS";
  etiqueta: string;
  total: number;
}

/** Indicadores de gestión (`GET /api/dashboard/gestion`); los tiempos en horas, `null` sin datos. */
export interface GestionKpis {
  desde: string;
  hasta: string;
  pendientesAhora: number;
  registradasSinAtender: number;
  enAtencion: number;
  resueltasSinCerrar: number;
  cerradasEnPeriodo: number;
  reaperturasEnPeriodo: number;
  medianaHorasPrimeraAtencion: number | null;
  medianaHorasResolucion: number | null;
  promedioHorasResolucion: number | null;
  /** Proporción de 0 a 1. */
  tasaReapertura: number | null;
  antiguedadPendientes: TramoAntiguedad[];
}

/** Filtros de la consulta de auditoría. */
export interface FiltroAuditoria extends FiltroPeriodo {
  /** Valor de `GET /api/auditoria/acciones`; vacío = todas. */
  accion: string;
  /** DNI completo o sus primeros dígitos; vacío = sin filtro. */
  q: string;
}

/** Formato común de los listados paginados (`PaginaResponse`). */
export interface Pagina<T> {
  contenido: T[];
  pagina: number;
  tamano: number;
  totalElementos: number;
  totalPaginas: number;
}

export interface ConteoGravedad {
  idNivelGravedad: number;
  nombreNivel: string;
  orden: number;
  total: number;
}

export interface Kpis {
  desde: string;
  hasta: string;
  incidenciasHoy: number;
  incidenciasPeriodo: number;
  /** Periodo anterior: mismo largo, justo antes de `desde`. */
  desdeAnterior: string;
  hastaAnterior: string;
  incidenciasPeriodoAnterior: number;
  porGravedad: ConteoGravedad[];
}

/** Incidencias de una zona o de un tipo de evento. */
export interface Conteo {
  id: number;
  nombre: string;
  total: number;
}

export interface PuntoSerie {
  inicio: string;
  fin: string;
  total: number;
}

export interface SerieTiempo {
  agrupacion: Agrupacion;
  desde: string;
  hasta: string;
  puntos: PuntoSerie[];
}

export interface DespliegueZona {
  idZona: number;
  nombreZona: string;
  /** Vigilantes activos en la zona efectiva: por zona asignada o por cobertura temporal vigente. */
  vigilantesActivos: number;
  /** De ellos, los que están por una cobertura temporal. */
  vigilantesEnCobertura: number;
}

/** Carga de una zona (`GET /api/dashboard/carga-por-zona`, RF-07). */
export interface CargaZona {
  idZona: number;
  nombreZona: string;
  incidencias: number;
  vigilantesActivos: number;
  /** `null` si la zona no tiene vigilantes activos. */
  incidenciasPorVigilante: number | null;
  /** De los vigilantes activos, los que están por una cobertura temporal vigente. */
  vigilantesEnCobertura: number;
}

/** Vigilante con su zona (`GET /api/dashboard/vigilantes`); sin DNI ni contraseña. */
export interface VigilanteZona {
  idUsuario: number;
  nombres: string;
  apellidoPaterno: string;
  apellidoMaterno: string | null;
  idZona: number | null;
  nombreZona: string | null;
  estadoActivo: boolean;
  /** Cobertura temporal vigente en otra zona; `null` si está en su zona asignada. */
  cobertura: Cobertura | null;
}

/** Usuario que registró una incidencia o realizó una acción (sin contraseña ni rol). */
export interface Registrador {
  idUsuario: number;
  dni: string;
  nombreCompleto: string;
}

export interface IncidenciaHistorial {
  idIncidencia: number;
  fechaHora: string;
  fechaRegistro: string;
  descripcion: string;
  zona: Zona;
  tipoEvento: TipoEvento;
  nivelGravedad: NivelGravedad;
  usuario: Registrador;
  /** Estado actual del caso (RF-10). */
  estadoAtencion: EstadoAtencion;
}

/** Fila de "Mis incidencias" (`GET /api/incidencias/mias`): una incidencia propia, sin repetir quién la registró. */
export interface MiIncidencia {
  idIncidencia: number;
  fechaHora: string;
  fechaRegistro: string;
  descripcion: string;
  zona: Zona;
  tipoEvento: TipoEvento;
  nivelGravedad: NivelGravedad;
  /** Hasta cuándo puede corregirla su autor; `null` si el plazo venció o el caso ya no está en REGISTRADA. */
  editableHasta: string | null;
  /** Estado actual del caso (RF-10). */
  estadoAtencion: EstadoAtencion;
}

export interface AccionAuditoria {
  valor: string;
  etiqueta: string;
}

export interface RegistroAuditoria {
  idAuditoria: number;
  fechaHora: string;
  accion: string;
  accionEtiqueta: string;
  /** `null` si no se identificó al usuario (p. ej. DNI inexistente en un login fallido). */
  usuario: Registrador | null;
  dniIntentado: string | null;
  detalle: Record<string, unknown> | null;
}

// ---------------------------------------------------------------------------------------------------------------
// Gestión de personal y catálogos (RF-02 y RF-09), solo Administrador

/** Rol del selector del formulario de usuarios (`GET /api/catalogos/roles`). */
export interface RolCatalogo {
  idRol: number;
  nombreRol: Rol;
}

/** Usuario de la gestión de personal (`UsuarioResponse`); nunca trae la contraseña. */
export interface UsuarioGestion {
  idUsuario: number;
  dni: string;
  nombres: string;
  apellidoPaterno: string;
  apellidoMaterno: string | null;
  idRol: number;
  rol: Rol;
  idZona: number | null;
  nombreZona: string | null;
  estadoActivo: boolean;
}

/** Cuerpo de `POST /api/usuarios` y `PUT /api/usuarios/{id}`; `contrasena: null` en la edición la conserva. */
export interface UsuarioRequest {
  dni: string;
  nombres: string;
  apellidoPaterno: string;
  apellidoMaterno: string | null;
  contrasena: string | null;
  idRol: number;
  idZona: number | null;
}

/** Filtros del listado de personal. `null` o vacío = sin filtro. */
export interface FiltroUsuarios {
  q: string;
  idRol: number | null;
  idZona: number | null;
  activo: boolean | null;
}

/** Cuerpo de `POST /api/zonas` y `PUT /api/zonas/{id}`. */
export interface ZonaRequest {
  nombreZona: string;
  departamento: string;
  provincia: string;
  distrito: string;
  referencia: string | null;
  descripcion: string | null;
}

/** Filtros del listado de zonas: `nombre` contiene; departamento, provincia y distrito exactos; `q` en referencia o descripción. */
export interface FiltroZonas {
  nombre: string;
  departamento: string;
  provincia: string;
  distrito: string;
  activo: boolean | null;
  q: string;
}
