import { datosEstado } from "@/lib/estadosCaso";
import type { EstadoAtencion } from "@/lib/tipos";

/**
 * Insignia del estado de atención de un caso (RF-10) con su nombre en texto, para que no dependa solo del color.
 * Sus colores son distintos de los de gravedad.
 */
export default function InsigniaEstadoCaso({ estado }: { estado: EstadoAtencion }) {
  return (
    <span
      data-estado={estado.codigo}
      className={`inline-block whitespace-nowrap rounded-md px-2 py-0.5 text-xs font-semibold ring-1 ${datosEstado(estado.codigo).insignia}`}
    >
      {estado.nombre}
    </span>
  );
}
