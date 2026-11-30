// Estados de atención de un caso (RF-10). Espejo de la tabla fija `estado_atencion` y del enum `EstadoAtencion` del
// backend: los códigos y nombres no cambian, así el filtro de la URL y su chip no necesitan consultar la API.
// Los colores son distintos de los de gravedad (verde, amarillo, naranja y rojo) para no confundirlos.

import type { AccionCaso, CodigoEstado } from "./tipos";

interface DatosEstado {
  codigo: CodigoEstado;
  nombre: string;
  /** Texto para la advertencia del filtro: "Solo incidencias que hoy están <en atención>". */
  enFrase: string;
  /** Clases de la insignia. */
  insignia: string;
  /** Color para acentos y tarjetas (hex). */
  hex: string;
}

/** Los cuatro estados en el orden del flujo. */
export const ESTADOS_CASO: readonly DatosEstado[] = [
  {
    codigo: "REGISTRADA",
    nombre: "Registrada",
    enFrase: "registradas (sin atender)",
    insignia: "bg-sky-100 text-sky-900 ring-sky-600/30",
    hex: "#0284c7",
  },
  {
    codigo: "EN_ATENCION",
    nombre: "En atención",
    enFrase: "en atención",
    insignia: "bg-violet-100 text-violet-900 ring-violet-600/30",
    hex: "#7c3aed",
  },
  {
    codigo: "RESUELTA",
    nombre: "Resuelta",
    enFrase: "resueltas (sin cerrar)",
    insignia: "bg-teal-100 text-teal-900 ring-teal-600/30",
    hex: "#0d9488",
  },
  {
    codigo: "CERRADA",
    nombre: "Cerrada",
    enFrase: "cerradas",
    insignia: "bg-slate-200 text-slate-800 ring-slate-500/30",
    hex: "#475569",
  },
];

/** Indica si un texto (p. ej. el parámetro `estado` de la URL) es un código de estado válido. */
export function esCodigoEstado(valor: string | null | undefined): valor is CodigoEstado {
  return ESTADOS_CASO.some((e) => e.codigo === valor);
}

/** Datos de un estado por su código. */
export function datosEstado(codigo: CodigoEstado): DatosEstado {
  return ESTADOS_CASO.find((e) => e.codigo === codigo) ?? ESTADOS_CASO[0];
}

/**
 * Nombre del botón de una acción permitida: "Atender" (a EN_ATENCION), "Resolver", "Cerrar" o "Reabrir" (vuelta a
 * EN_ATENCION de un caso resuelto o cerrado).
 */
export function etiquetaAccion(accion: AccionCaso): string {
  if (accion.esReapertura) return "Reabrir";
  switch (accion.estadoNuevo.codigo) {
    case "EN_ATENCION":
      return "Atender";
    case "RESUELTA":
      return "Resolver";
    case "CERRADA":
      return "Cerrar";
    default:
      return `Pasar a ${accion.estadoNuevo.nombre}`;
  }
}
