"use client";

import SelectorPeriodo from "@/components/SelectorPeriodo";
import { ESTADOS_CASO, datosEstado, esCodigoEstado } from "@/lib/estadosCaso";
import { FILTRO_INICIAL } from "@/lib/filtrosUrl";
import type { Catalogos } from "@/lib/servicios";
import type { FiltroIncidencias, FiltroPeriodo } from "@/lib/tipos";
import type { useConsulta } from "@/lib/useConsulta";

export { FILTRO_INICIAL };

/** Resultado de `useConsulta(cargarCatalogosFiltro)`: lo carga la pantalla para compartirlo con otros componentes. */
export type ConsultaCatalogos = ReturnType<typeof useConsulta<Catalogos>>;

interface Props {
  valor: FiltroIncidencias;
  onCambio: (filtro: FiltroIncidencias) => void;
  /** Zonas, tipos y niveles para las listas (incluye los inactivos, marcados "(inactiva)"). */
  catalogos: ConsultaCatalogos;
  /** Oculta el enlace "Quitar filtros" (el dashboard tiene su barra de filtros activos con "Quitar filtros"). */
  sinQuitar?: boolean;
}

/**
 * Filtros del historial, la exportación y el dashboard: periodo, zona, gravedad, tipo de evento y estado actual del
 * caso (RF-10). Las listas salen de los catálogos para filtros (activos e inactivos); los estados son fijos. Cada
 * cambio se aplica al momento. Con un estado elegido se advierte que cuenta el estado de hoy, no el del periodo.
 */
export default function FiltrosIncidencia({ valor, onCambio, catalogos, sinQuitar = false }: Props) {
  const deshabilitado = catalogos.cargando || !!catalogos.error;

  function cambiarPeriodo(periodo: FiltroPeriodo) {
    onCambio({ ...valor, periodo: periodo.periodo, desde: periodo.desde, hasta: periodo.hasta });
  }

  // Un id que no está entre las opciones (p. ej. una zona inactiva llegada por la URL) se muestra igual.
  function conElegido(opciones: { valor: number; etiqueta: string }[], id: number | null, prefijo: string) {
    return id === null || opciones.some((o) => o.valor === id) || !catalogos.datos
      ? opciones
      : [...opciones, { valor: id, etiqueta: `${prefijo} n.° ${id}` }];
  }

  const hayFiltros =
    valor.idZona !== null || valor.idNivelGravedad !== null || valor.idTipoEvento !== null || valor.estado !== null;

  return (
    <div className="space-y-3">
      {/* La clave lo reinicia cuando el periodo cambia desde fuera (p. ej. "Atrás" en el navegador). */}
      <SelectorPeriodo
        key={`${valor.periodo}|${valor.desde ?? ""}|${valor.hasta ?? ""}`}
        valor={valor}
        onCambio={cambiarPeriodo}
      />
      <div className="flex flex-wrap items-end gap-3">
        <Seleccion
          id="filtro-zona"
          etiqueta="Zona"
          todos="Todas las zonas"
          valor={valor.idZona}
          opciones={conElegido(
            catalogos.datos?.zonas.map((z) => ({ valor: z.idZona, etiqueta: z.nombreZona })) ?? [],
            valor.idZona,
            "Zona",
          )}
          deshabilitado={deshabilitado}
          onCambio={(idZona) => onCambio({ ...valor, idZona })}
        />
        <Seleccion
          id="filtro-gravedad"
          etiqueta="Gravedad"
          todos="Todas"
          valor={valor.idNivelGravedad}
          opciones={conElegido(
            catalogos.datos?.niveles.map((n) => ({ valor: n.idNivelGravedad, etiqueta: n.nombreNivel })) ?? [],
            valor.idNivelGravedad,
            "Nivel",
          )}
          deshabilitado={deshabilitado}
          onCambio={(idNivelGravedad) => onCambio({ ...valor, idNivelGravedad })}
        />
        <Seleccion
          id="filtro-tipo"
          etiqueta="Tipo de evento"
          todos="Todos los tipos"
          valor={valor.idTipoEvento}
          opciones={conElegido(
            catalogos.datos?.tipos.map((t) => ({ valor: t.idTipoEvento, etiqueta: t.nombreTipoEvento })) ?? [],
            valor.idTipoEvento,
            "Tipo",
          )}
          deshabilitado={deshabilitado}
          onCambio={(idTipoEvento) => onCambio({ ...valor, idTipoEvento })}
        />
        <div className="w-full sm:w-52">
          <label htmlFor="filtro-estado" className="mb-1 block text-sm font-semibold text-slate-700">
            Estado actual
          </label>
          <select
            id="filtro-estado"
            value={valor.estado ?? ""}
            onChange={(e) => onCambio({ ...valor, estado: esCodigoEstado(e.target.value) ? e.target.value : null })}
            className={CLASE_SELECT}
          >
            <option value="">Todos los estados</option>
            {ESTADOS_CASO.map((e) => (
              <option key={e.codigo} value={e.codigo}>
                {e.nombre}
              </option>
            ))}
          </select>
        </div>
        {hayFiltros && !sinQuitar && (
          <button
            type="button"
            onClick={() => onCambio({ ...valor, idZona: null, idNivelGravedad: null, idTipoEvento: null, estado: null })}
            className="py-2 text-sm font-semibold text-blue-900 underline"
          >
            Quitar filtros
          </button>
        )}
      </div>
      {valor.estado && <AdvertenciaEstado estado={valor.estado} />}
      {catalogos.error && (
        <p role="alert" className="text-sm text-red-600">
          No se pudieron cargar las zonas, tipos y niveles: {catalogos.error.mensaje}{" "}
          <button type="button" onClick={catalogos.recargar} className="font-semibold underline">
            Reintentar
          </button>
        </p>
      )}
    </div>
  );
}

const CLASE_SELECT =
  "w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 outline-none focus:border-blue-900 focus:ring-4 focus:ring-blue-900/20 disabled:bg-slate-100";

/**
 * Advertencia del filtro de estado: cuenta el estado que el caso tiene hoy, no el que tenía en el periodo, así que
 * los números pueden cambiar a medida que se gestionan los casos.
 */
export function AdvertenciaEstado({ estado }: { estado: NonNullable<FiltroIncidencias["estado"]> }) {
  return (
    <p data-testid="advertencia-estado" className="rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-900 ring-1 ring-amber-200">
      Solo incidencias que hoy están {datosEstado(estado).enFrase}. Cuenta el estado actual del caso, no el que tenía
      en el periodo.
    </p>
  );
}

interface PropsSeleccion {
  id: string;
  etiqueta: string;
  todos: string;
  valor: number | null;
  opciones: { valor: number; etiqueta: string }[];
  deshabilitado: boolean;
  onCambio: (valor: number | null) => void;
}

function Seleccion({ id, etiqueta, todos, valor, opciones, deshabilitado, onCambio }: PropsSeleccion) {
  return (
    <div className="w-full sm:w-52">
      <label htmlFor={id} className="mb-1 block text-sm font-semibold text-slate-700">
        {etiqueta}
      </label>
      <select
        id={id}
        value={valor ?? ""}
        disabled={deshabilitado}
        onChange={(e) => onCambio(e.target.value === "" ? null : Number(e.target.value))}
        className={CLASE_SELECT}
      >
        <option value="">{todos}</option>
        {opciones.map((o) => (
          <option key={o.valor} value={o.valor}>
            {o.etiqueta}
          </option>
        ))}
      </select>
    </div>
  );
}
