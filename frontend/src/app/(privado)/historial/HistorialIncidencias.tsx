"use client";

import Link from "next/link";
import { Fragment, useCallback, useState } from "react";
import Alerta from "@/components/Alerta";
import Boton from "@/components/Boton";
import ChipsFiltros from "@/components/ChipsFiltros";
import DetalleIncidencia, { InsigniaGravedad } from "@/components/DetalleIncidencia";
import EstadoDatos from "@/components/EstadoDatos";
import FiltrosIncidencia from "@/components/FiltrosIncidencia";
import InsigniaEstadoCaso from "@/components/InsigniaEstadoCaso";
import Paginacion from "@/components/Paginacion";
import { errorDeApi } from "@/lib/api";
import { formatearFechaHora } from "@/lib/fechas";
import { buscarIncidencias, cargarCatalogosFiltro, exportarReporte, type FormatoReporte } from "@/lib/servicios";
import type { FiltroIncidencias, IncidenciaHistorial } from "@/lib/tipos";
import { useConsulta } from "@/lib/useConsulta";
import { useFiltroUrl } from "@/lib/useFiltroUrl";

type EstadoExportacion =
  | { tipo: "inactivo" }
  | { tipo: "generando"; formato: FormatoReporte }
  | { tipo: "listo"; nombre: string }
  | { tipo: "error"; mensaje: string };

/**
 * Historial de incidencias: filtros (periodo, zona, gravedad, tipo y estado actual) guardados en la URL, chips de los
 * filtros activos, tabla paginada en el servidor con el estado del caso, detalle por fila y "Abrir caso" (su
 * seguimiento), y exportación a Excel o PDF con los mismos filtros vigentes. Un enlace con `?periodo=&idZona=…`
 * (por ejemplo, "Ver en historial" del dashboard) abre el historial ya filtrado.
 */
export default function HistorialIncidencias() {
  const { filtro, consulta: claveFiltro, aplicar } = useFiltroUrl();
  const catalogos = useConsulta(cargarCatalogosFiltro);
  // La página y la fila abierta valen para la consulta en que se eligieron: si los filtros de la URL cambian
  // (también con "Atrás"), se vuelve a la primera página.
  const [posicion, setPosicion] = useState<{ clave: string; pagina: number; abierta: number | null }>({
    clave: claveFiltro,
    pagina: 0,
    abierta: null,
  });
  const vigente = posicion.clave === claveFiltro;
  const pagina = vigente ? posicion.pagina : 0;
  const abierta = vigente ? posicion.abierta : null;
  const irAPagina = (p: number) => setPosicion({ clave: claveFiltro, pagina: p, abierta: null });
  const abrirDetalle = (id: number | null) => setPosicion({ clave: claveFiltro, pagina, abierta: id });
  const [tamano, setTamano] = useState(20);
  const [exportacion, setExportacion] = useState<EstadoExportacion>({ tipo: "inactivo" });

  const consulta = useConsulta(useCallback(() => buscarIncidencias(filtro, pagina, tamano), [filtro, pagina, tamano]));

  function cambiarFiltro(nuevo: FiltroIncidencias) {
    aplicar(nuevo);
  }

  async function exportar(formato: FormatoReporte) {
    setExportacion({ tipo: "generando", formato });
    try {
      const nombre = await exportarReporte(formato, filtro);
      setExportacion({ tipo: "listo", nombre });
    } catch (e) {
      const error = errorDeApi(e);
      setExportacion({ tipo: "error", mensaje: [error.mensaje, ...error.detalles].join(" · ") });
    }
  }

  const generando = exportacion.tipo === "generando";

  return (
    <div className="space-y-5">
      <section className="rounded-2xl bg-white p-4 shadow-sm sm:p-5">
        <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold text-blue-900">Historial de incidencias</h1>
            <p className="text-sm text-slate-500">De la más reciente a la más antigua. Sin filtros: últimos 30 días.</p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Boton variante="secundario" className="py-2 text-sm" disabled={generando} onClick={() => exportar("excel")}>
              {generando && exportacion.formato === "excel" ? "Generando…" : "Exportar Excel"}
            </Boton>
            <Boton variante="secundario" className="py-2 text-sm" disabled={generando} onClick={() => exportar("pdf")}>
              {generando && exportacion.formato === "pdf" ? "Generando…" : "Exportar PDF"}
            </Boton>
          </div>
        </div>
        <FiltrosIncidencia valor={filtro} onCambio={cambiarFiltro} catalogos={catalogos} sinQuitar />
        <div data-testid="barra-filtros" className="mt-3 border-t border-slate-100 pt-3">
          <ChipsFiltros filtro={filtro} catalogos={catalogos.datos} onCambio={cambiarFiltro} />
        </div>
        {exportacion.tipo === "listo" && (
          <div className="mt-3">
            <Alerta tipo="exito">Se descargó {exportacion.nombre} con los filtros vigentes.</Alerta>
          </div>
        )}
        {exportacion.tipo === "error" && (
          <div className="mt-3">
            <Alerta tipo="error">No se pudo exportar: {exportacion.mensaje}</Alerta>
          </div>
        )}
      </section>

      <section className="rounded-2xl bg-white p-4 shadow-sm sm:p-5">
        <EstadoDatos
          cargando={consulta.cargando}
          error={consulta.error}
          vacio={consulta.datos?.contenido.length === 0}
          mensajeVacio="No hay incidencias con estos filtros."
          onReintentar={consulta.recargar}
        >
          {consulta.datos && (
            <>
              <TablaIncidencias filas={consulta.datos.contenido} abierta={abierta} onAlternar={abrirDetalle} />
              <Paginacion
                pagina={consulta.datos.pagina}
                totalPaginas={consulta.datos.totalPaginas}
                totalElementos={consulta.datos.totalElementos}
                tamano={tamano}
                onPagina={irAPagina}
                onTamano={(t) => {
                  setTamano(t);
                  irAPagina(0);
                }}
              />
            </>
          )}
        </EstadoDatos>
      </section>
    </div>
  );
}

interface PropsTabla {
  filas: IncidenciaHistorial[];
  abierta: number | null;
  onAlternar: (id: number | null) => void;
}

function TablaIncidencias({ filas, abierta, onAlternar }: PropsTabla) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[820px] text-left text-sm">
        <thead className="border-b border-slate-200 text-slate-500">
          <tr>
            <th scope="col" className="py-2 pr-3 font-semibold">Fecha</th>
            <th scope="col" className="py-2 pr-3 font-semibold">Zona</th>
            <th scope="col" className="py-2 pr-3 font-semibold">Tipo</th>
            <th scope="col" className="py-2 pr-3 font-semibold">Gravedad</th>
            <th scope="col" className="py-2 pr-3 font-semibold">Estado</th>
            <th scope="col" className="py-2 pr-3 font-semibold">Usuario</th>
            <th scope="col" className="py-2 font-semibold">
              <span className="sr-only">Detalle</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {filas.map((fila) => {
            const expandida = abierta === fila.idIncidencia;
            const idDetalle = `detalle-${fila.idIncidencia}`;
            return (
              <Fragment key={fila.idIncidencia}>
                <tr className="border-b border-slate-100 align-top">
                  <td className="whitespace-nowrap py-2 pr-3 text-slate-800">{formatearFechaHora(fila.fechaHora)}</td>
                  <td className="py-2 pr-3 text-slate-800">{fila.zona.nombreZona}</td>
                  <td className="py-2 pr-3 text-slate-800">{fila.tipoEvento.nombreTipoEvento}</td>
                  <td className="py-2 pr-3">
                    <InsigniaGravedad nivel={fila.nivelGravedad} />
                  </td>
                  <td className="py-2 pr-3">
                    <InsigniaEstadoCaso estado={fila.estadoAtencion} />
                  </td>
                  <td className="py-2 pr-3 text-slate-800">
                    {fila.usuario.nombreCompleto}
                    <span className="block text-xs text-slate-500">DNI {fila.usuario.dni}</span>
                  </td>
                  <td className="py-2 text-right">
                    <div className="flex justify-end gap-4">
                    <Link
                      href={`/incidencias/${fila.idIncidencia}`}
                      className="whitespace-nowrap text-sm font-semibold text-blue-900 underline"
                    >
                      Abrir caso
                    </Link>
                    <button
                      type="button"
                      aria-expanded={expandida}
                      aria-controls={idDetalle}
                      onClick={() => onAlternar(expandida ? null : fila.idIncidencia)}
                      className="whitespace-nowrap text-sm font-semibold text-blue-900 underline"
                    >
                      {expandida ? "Ocultar" : "Ver detalle"}
                    </button>
                    </div>
                  </td>
                </tr>
                {expandida && (
                  <tr id={idDetalle} className="border-b border-slate-100 bg-slate-50">
                    <td colSpan={7} className="px-3 py-3">
                      <DetalleIncidencia {...fila} />
                    </td>
                  </tr>
                )}
              </Fragment>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
