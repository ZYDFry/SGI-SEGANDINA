import Tarjeta from "@/components/Tarjeta";
import {
  ETIQUETAS_PERMISO,
  MATRIZ_PERMISOS,
  PERMISOS_USADOS,
  ROLES_MATRIZ,
  type AccionPermiso,
  type Celda,
  type Permiso,
} from "@/lib/permisos";

const ESTILOS: Record<Permiso, string> = {
  si: "bg-green-100 text-green-800",
  no: "bg-slate-200 text-slate-600",
  condicion: "bg-amber-100 text-amber-900",
  planificado: "border border-dashed border-blue-400 bg-blue-50 text-blue-800",
};

// Solo los permisos que usa alguna fila: "Planificado" vuelve a la leyenda si una función se anuncia antes de existir.
const ORDEN_LEYENDA: Permiso[] = (["si", "condicion", "no", "planificado"] as const).filter((p) => PERMISOS_USADOS.has(p));

const DESCRIPCION_LEYENDA: Record<Permiso, string> = {
  si: "Puede hacerlo.",
  condicion: "Puede, con la condición indicada.",
  no: "La API responde 403.",
  planificado: "La función aún no existe.",
};

/** Insignia del estado de una acción para un rol; el texto, no solo el color, indica el estado. */
function InsigniaPermiso({ celda }: { celda: Celda }) {
  return (
    <span className="inline-flex flex-col items-start gap-0.5">
      <span className={`inline-block rounded-full px-2 py-0.5 text-xs font-semibold ${ESTILOS[celda.permiso]}`}>
        {ETIQUETAS_PERMISO[celda.permiso]}
      </span>
      {celda.nota && <span className="text-xs text-slate-600">{celda.nota}</span>}
    </span>
  );
}

function Accion({ accion }: { accion: AccionPermiso }) {
  return (
    <>
      <span className="font-medium text-slate-800">{accion.accion}</span>
      {accion.api && <span className="mt-0.5 block break-words font-mono text-[11px] text-slate-500">{accion.api}</span>}
    </>
  );
}

/**
 * Matriz de roles y permisos por módulo y acción. Solo lectura: refleja las reglas que aplica la API (en cada
 * petición) y no cambia ningún permiso. Tabla desde `sm`; en el celular, una lista por acción con los tres roles.
 */
export default function MatrizPermisos() {
  return (
    <div className="space-y-5">
      <section className="rounded-2xl bg-white p-4 shadow-sm sm:p-5">
        <h1 className="text-2xl font-bold text-blue-900">Roles y permisos</h1>
        <p className="mt-1 text-sm text-slate-600">
          Qué puede hacer cada rol en cada módulo. Solo informativo: la API aplica estos permisos en cada petición.
        </p>
        <ul className="mt-3 flex flex-wrap gap-x-5 gap-y-2" aria-label="Leyenda">
          {ORDEN_LEYENDA.map((p) => (
            <li key={p} className="flex items-center gap-2 text-sm text-slate-700">
              <InsigniaPermiso celda={{ permiso: p }} />
              <span>{DESCRIPCION_LEYENDA[p]}</span>
            </li>
          ))}
        </ul>
      </section>

      {MATRIZ_PERMISOS.map((modulo) => (
        <Tarjeta key={modulo.modulo} titulo={modulo.modulo}>
          {/* Desde sm: tabla con una columna por rol */}
          <div className="hidden overflow-x-auto sm:block">
            <table className="w-full table-fixed text-left text-sm">
              <caption className="sr-only">Permisos de {modulo.modulo}</caption>
              <thead className="border-b border-slate-200 text-slate-500">
                <tr>
                  <th scope="col" className="w-2/5 py-2 pr-3 font-semibold">
                    Acción
                  </th>
                  {ROLES_MATRIZ.map((rol) => (
                    <th key={rol} scope="col" className="py-2 pr-3 font-semibold">
                      {rol}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {modulo.acciones.map((accion) => (
                  <tr key={accion.accion} className="border-b border-slate-100 align-top last:border-0">
                    <th scope="row" className="py-2 pr-3 font-normal">
                      <Accion accion={accion} />
                    </th>
                    {ROLES_MATRIZ.map((rol) => (
                      <td key={rol} className="py-2 pr-3">
                        <InsigniaPermiso celda={accion.celdas[rol]} />
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {/* Celular: cada acción con sus tres roles */}
          <ul className="space-y-3 sm:hidden" aria-label={`Permisos de ${modulo.modulo}`}>
            {modulo.acciones.map((accion) => (
              <li key={accion.accion} className="rounded-xl border border-slate-200 p-3">
                <p className="text-sm">
                  <Accion accion={accion} />
                </p>
                <dl className="mt-2 space-y-2">
                  {ROLES_MATRIZ.map((rol) => (
                    <div key={rol} className="flex items-start justify-between gap-3">
                      <dt className="text-sm font-semibold text-slate-600">{rol}</dt>
                      <dd className="text-right">
                        <InsigniaPermiso celda={accion.celdas[rol]} />
                      </dd>
                    </div>
                  ))}
                </dl>
              </li>
            ))}
          </ul>
        </Tarjeta>
      ))}
    </div>
  );
}
