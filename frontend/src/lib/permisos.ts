// Matriz de roles y permisos que muestra la pantalla "Roles y permisos" (solo Administrador).
// Es solo informativa: describe las reglas que aplica la API (SecurityConfig y los servicios del backend) en cada
// petición; cambiar este archivo no cambia ningún permiso.

import type { Rol } from "./tipos";

/** Estado de una acción para un rol ("planificado": la función aún no existe; hoy ninguna fila lo usa). */
export type Permiso = "si" | "no" | "condicion" | "planificado";

export interface Celda {
  permiso: Permiso;
  /** Condición que aplica el backend, p. ej. "Solo en su zona asignada". */
  nota?: string;
}

export interface AccionPermiso {
  accion: string;
  /** Rutas de la API que la cubren; sin valor si la función aún no existe. */
  api?: string;
  celdas: Record<Rol, Celda>;
}

export interface ModuloPermisos {
  modulo: string;
  acciones: AccionPermiso[];
}

/** Columnas de la matriz, en el orden en que se muestran. */
export const ROLES_MATRIZ: Rol[] = ["Administrador", "Supervisor", "Vigilante"];

export const ETIQUETAS_PERMISO: Record<Permiso, string> = {
  si: "Sí",
  no: "No",
  condicion: "Con condición",
  planificado: "Planificado",
};

const SI: Celda = { permiso: "si" };
const NO: Celda = { permiso: "no" };
const con = (nota: string): Celda => ({ permiso: "condicion", nota });

/** Fila con el mismo valor para los tres roles. */
const todos = (celda: Celda): Record<Rol, Celda> => ({ Administrador: celda, Supervisor: celda, Vigilante: celda });

export const MATRIZ_PERMISOS: ModuloPermisos[] = [
  {
    modulo: "Registrar incidencias",
    acciones: [
      {
        accion: "Registrar incidencia",
        api: "POST /api/incidencias",
        celdas: {
          Administrador: con("En cualquier zona activa"),
          Supervisor: NO,
          Vigilante: con("Solo en su zona asignada, y esta debe estar activa"),
        },
      },
      {
        accion: "Corregir la incidencia propia",
        api: "PUT /api/incidencias/{id}",
        celdas: {
          Administrador: con("Solo el autor, durante 15 minutos desde que se guardó"),
          Supervisor: NO,
          Vigilante: con("Solo el autor, durante 15 minutos; no puede cambiar la zona"),
        },
      },
    ],
  },
  {
    modulo: "Mis incidencias",
    acciones: [
      {
        accion: "Ver las incidencias que registró uno mismo",
        api: "GET /api/incidencias/mias",
        celdas: { Administrador: SI, Supervisor: NO, Vigilante: SI },
      },
    ],
  },
  {
    modulo: "Historial",
    acciones: [
      {
        accion: "Ver y filtrar el historial de incidencias",
        api: "GET /api/incidencias",
        celdas: { Administrador: SI, Supervisor: SI, Vigilante: NO },
      },
    ],
  },
  {
    modulo: "Dashboard y despliegue",
    acciones: [
      {
        accion: "Ver indicadores, gráficos, carga por zona y vigilantes por zona",
        api: "GET /api/dashboard/**",
        celdas: { Administrador: SI, Supervisor: SI, Vigilante: NO },
      },
    ],
  },
  {
    modulo: "Reportes",
    acciones: [
      {
        accion: "Exportar a Excel y PDF",
        api: "GET /api/reportes/excel, /api/reportes/pdf",
        celdas: { Administrador: SI, Supervisor: SI, Vigilante: NO },
      },
    ],
  },
  {
    modulo: "Gestión de casos",
    acciones: [
      {
        accion: "Ver el detalle de un caso con su historial de estados",
        api: "GET /api/incidencias/{id}",
        celdas: { Administrador: SI, Supervisor: SI, Vigilante: con("Solo las que registró, sin acciones") },
      },
      {
        accion: "Cambiar el estado del caso: atender, resolver, cerrar y reabrir",
        api: "POST /api/incidencias/{id}/estados",
        celdas: {
          Administrador: con("Solo las transiciones permitidas desde el estado actual, con comentario"),
          Supervisor: con("Solo las transiciones permitidas desde el estado actual, con comentario"),
          Vigilante: NO,
        },
      },
      {
        accion: "Ver los indicadores de atención de casos",
        api: "GET /api/dashboard/gestion",
        celdas: { Administrador: SI, Supervisor: SI, Vigilante: NO },
      },
    ],
  },
  {
    modulo: "Reasignar zonas",
    acciones: [
      {
        accion: "Mover un Vigilante a otra zona",
        api: "PATCH /api/usuarios/{id}/zona",
        celdas: {
          Administrador: con("Solo Vigilantes activos, a una zona activa distinta de la actual"),
          Supervisor: con("Solo Vigilantes activos, a una zona activa distinta de la actual"),
          Vigilante: NO,
        },
      },
    ],
  },
  {
    modulo: "Usuarios",
    acciones: [
      {
        accion: "Listar, crear, editar y activar o desactivar usuarios",
        api: "/api/usuarios/**",
        celdas: {
          Administrador: con("No puede quitarse a sí mismo el rol de Administrador; un Vigilante debe tener zona"),
          Supervisor: NO,
          Vigilante: NO,
        },
      },
    ],
  },
  {
    modulo: "Contraseñas",
    acciones: [
      {
        accion: "Cambiar la contraseña propia",
        api: "PATCH /api/usuarios/me/contrasena",
        celdas: todos(SI),
      },
      {
        accion: "Restablecer la contraseña de otro usuario",
        api: "PATCH /api/usuarios/{id}/contrasena",
        celdas: { Administrador: con("Queda como temporal: el usuario debe cambiarla al entrar"), Supervisor: NO, Vigilante: NO },
      },
    ],
  },
  {
    modulo: "Catálogos",
    acciones: [
      {
        accion: "Gestionar zonas, tipos de evento y niveles de gravedad",
        api: "/api/zonas/**, /api/tipos-evento/**, /api/niveles-gravedad/**",
        celdas: { Administrador: SI, Supervisor: NO, Vigilante: NO },
      },
      {
        accion: "Leer los catálogos activos para los formularios",
        api: "GET /api/catalogos/zonas, /tipos-evento, /niveles-gravedad, /roles",
        celdas: todos(SI),
      },
      {
        accion: "Leer los catálogos con inactivos para filtrar",
        api: "GET /api/catalogos/filtros",
        celdas: { Administrador: SI, Supervisor: SI, Vigilante: NO },
      },
    ],
  },
  {
    modulo: "Auditoría",
    acciones: [
      {
        accion: "Consultar el registro de auditoría",
        api: "GET /api/auditoria",
        celdas: { Administrador: SI, Supervisor: NO, Vigilante: NO },
      },
    ],
  },
];

/** Permisos que aparecen en la matriz (la leyenda muestra solo estos). */
export const PERMISOS_USADOS: ReadonlySet<Permiso> = new Set(
  MATRIZ_PERMISOS.flatMap((m) => m.acciones.flatMap((a) => Object.values(a.celdas).map((c) => c.permiso))),
);
