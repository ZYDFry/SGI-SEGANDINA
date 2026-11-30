import InsigniaEstadoCaso from "@/components/InsigniaEstadoCaso";
import { datosEstado } from "@/lib/estadosCaso";
import { formatearFechaHora } from "@/lib/fechas";
import type { CambioEstado } from "@/lib/tipos";

/**
 * Línea de tiempo del historial de estados de un caso (RF-10), del registro inicial al último cambio: estado nuevo,
 * de qué estado venía, quién y cuándo, el comentario (o el motivo de la reapertura) y, al resolver, el resultado.
 * Es solo lectura.
 */
export default function LineaTiempoCaso({ cambios }: { cambios: CambioEstado[] }) {
  return (
    <ol aria-label="Historial de estados" className="relative space-y-4 border-l-2 border-slate-200 pl-5">
      {cambios.map((cambio, i) => {
        const reapertura =
          cambio.estadoNuevo.codigo === "EN_ATENCION" &&
          (cambio.estadoAnterior?.codigo === "RESUELTA" || cambio.estadoAnterior?.codigo === "CERRADA");
        return (
          <li key={`${cambio.fechaHora}-${i}`} data-cambio={cambio.estadoNuevo.codigo} className="relative">
            <span
              aria-hidden="true"
              className="absolute -left-[27px] top-1 h-3 w-3 rounded-full ring-4 ring-white"
              style={{ backgroundColor: datosEstado(cambio.estadoNuevo.codigo).hex }}
            />
            <div className="flex flex-wrap items-center gap-2">
              <InsigniaEstadoCaso estado={cambio.estadoNuevo} />
              <span className="text-sm text-slate-700">
                {cambio.estadoAnterior
                  ? `${reapertura ? "Reabierta: de" : "De"} ${cambio.estadoAnterior.nombre} a ${cambio.estadoNuevo.nombre}`
                  : "Registro inicial"}
              </span>
            </div>
            <p className="mt-1 text-xs text-slate-500">
              {formatearFechaHora(cambio.fechaHora)} · {cambio.usuario.nombreCompleto}
            </p>
            {cambio.resultado && (
              <p className="mt-1 text-sm text-slate-800">
                <span className="font-semibold">Resultado:</span> {cambio.resultado.nombre}
              </p>
            )}
            {cambio.comentario && (
              <p className="mt-1 whitespace-pre-wrap break-words text-sm text-slate-800">
                <span className="font-semibold">{reapertura ? "Motivo de la reapertura:" : "Comentario:"}</span>{" "}
                {cambio.comentario}
              </p>
            )}
          </li>
        );
      })}
    </ol>
  );
}
