"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useCallback, useState, type ReactNode } from "react";
import Alerta from "@/components/Alerta";
import Boton from "@/components/Boton";
import DetalleIncidencia, { InsigniaGravedad } from "@/components/DetalleIncidencia";
import EstadoDatos from "@/components/EstadoDatos";
import InsigniaEstadoCaso from "@/components/InsigniaEstadoCaso";
import LineaTiempoCaso from "@/components/LineaTiempoCaso";
import { useSesion } from "@/context/SesionContext";
import { etiquetaAccion } from "@/lib/estadosCaso";
import { formatearFechaHora } from "@/lib/fechas";
import { RUTA_MIS_INCIDENCIAS } from "@/lib/roles";
import { obtenerDetalleCaso } from "@/lib/servicios";
import type { AccionCaso, DetalleCaso as Detalle } from "@/lib/tipos";
import { useConsulta } from "@/lib/useConsulta";
import CambiarEstadoCaso from "./CambiarEstadoCaso";

/**
 * Pantalla `/incidencias/[id]`: lee el id de la ruta y muestra el caso. Un id que no es un número muestra un aviso;
 * uno inexistente (o ajeno, para el Vigilante) muestra el 404 de la API.
 */
export default function DetalleCaso() {
  const { id } = useParams<{ id: string }>();
  const idIncidencia = /^\d{1,9}$/.test(id ?? "") ? Number(id) : null;
  return idIncidencia === null ? (
    <Alerta tipo="error">La incidencia indicada no es válida.</Alerta>
  ) : (
    <Caso key={idIncidencia} idIncidencia={idIncidencia} />
  );
}

/**
 * El caso: encabezado con su número y estado, el hecho, los botones de las acciones permitidas (solo Administrador y
 * Supervisor: la API no devuelve acciones al Vigilante) y la línea de tiempo del historial de estados. Al guardar un
 * cambio, la pantalla se actualiza con la respuesta de la API y muestra "Caso pasado a …".
 */
function Caso({ idIncidencia }: { idIncidencia: number }) {
  const { sesion } = useSesion();
  const router = useRouter();
  const consulta = useConsulta(useCallback(() => obtenerDetalleCaso(idIncidencia), [idIncidencia]));
  // Respuesta del último cambio de estado: reemplaza a la consulta hasta que se vuelva a cargar.
  const [actualizado, setActualizado] = useState<Detalle | null>(null);
  const [accion, setAccion] = useState<AccionCaso | null>(null);
  const [exito, setExito] = useState<string | null>(null);
  const detalle = actualizado ?? consulta.datos;

  const esGerencia = sesion?.usuario.rol === "Administrador" || sesion?.usuario.rol === "Supervisor";
  const volverA = esGerencia ? "/historial" : RUTA_MIS_INCIDENCIAS;

  function volver() {
    // Si se llegó desde el historial (o Mis incidencias), "Atrás" conserva sus filtros y su página.
    if (window.history.length > 1) router.back();
    else router.push(volverA);
  }

  function recargar() {
    setActualizado(null);
    setExito(null);
    consulta.recargar();
  }

  function alGuardar(nuevo: Detalle) {
    setAccion(null);
    setActualizado(nuevo);
    setExito(`Caso pasado a ${nuevo.estadoAtencion.nombre}.`);
  }

  return (
    <div className="space-y-5">
      <div>
        <button type="button" onClick={volver} className="text-sm font-semibold text-blue-900 underline">
          ← Volver
        </button>
      </div>
      <EstadoDatos
        cargando={consulta.cargando && !actualizado}
        error={actualizado ? null : consulta.error}
        vacio={false}
        onReintentar={consulta.recargar}
      >
        {detalle && (
          <>
            <section className="rounded-2xl bg-white p-4 shadow-sm sm:p-5">
              <div className="mb-3 flex flex-wrap items-center gap-3">
                <h1 className="text-2xl font-bold text-blue-900">Caso N.° {detalle.incidencia.idIncidencia}</h1>
                <span data-testid="estado-actual">
                  <InsigniaEstadoCaso estado={detalle.estadoAtencion} />
                </span>
              </div>
              <dl className="grid grid-cols-1 gap-x-6 gap-y-2 text-sm sm:grid-cols-2 lg:grid-cols-4">
                <Dato titulo="Fecha y hora">{formatearFechaHora(detalle.incidencia.fechaHora)}</Dato>
                <Dato titulo="Zona">{detalle.incidencia.zona.nombreZona}</Dato>
                <Dato titulo="Tipo de evento">{detalle.incidencia.tipoEvento.nombreTipoEvento}</Dato>
                <Dato titulo="Gravedad">
                  <InsigniaGravedad nivel={detalle.incidencia.nivelGravedad} />
                </Dato>
                <Dato titulo="Registrado por">{detalle.incidencia.usuario.nombreCompleto}</Dato>
              </dl>
              <div className="mt-3 rounded-lg bg-slate-50 p-3 text-sm">
                <DetalleIncidencia {...detalle.incidencia} />
              </div>
            </section>

            {exito && <Alerta tipo="exito">{exito}</Alerta>}

            {detalle.accionesPermitidas.length > 0 && (
              <section className="rounded-2xl bg-white p-4 shadow-sm sm:p-5" aria-labelledby="titulo-acciones">
                <h2 id="titulo-acciones" className="mb-1 text-lg font-bold text-blue-900">
                  Acciones
                </h2>
                <p className="mb-3 text-sm text-slate-500">
                  Solo las que se pueden hacer desde {detalle.estadoAtencion.nombre}.
                </p>
                <div className="flex flex-wrap gap-2">
                  {detalle.accionesPermitidas.map((a) => (
                    <Boton
                      key={`${a.estadoNuevo.codigo}-${a.esReapertura}`}
                      variante={a.esReapertura ? "secundario" : "primario"}
                      onClick={() => {
                        setExito(null);
                        setAccion(a);
                      }}
                    >
                      {etiquetaAccion(a)}
                    </Boton>
                  ))}
                </div>
              </section>
            )}

            <section className="rounded-2xl bg-white p-4 shadow-sm sm:p-5" aria-labelledby="titulo-historial">
              <h2 id="titulo-historial" className="mb-3 text-lg font-bold text-blue-900">
                Historial de estados
              </h2>
              <LineaTiempoCaso cambios={detalle.historialEstados} />
            </section>

            {!esGerencia && (
              <p className="text-sm text-slate-500">
                El Supervisor o el Administrador atienden y cierran el caso.{" "}
                <Link href={RUTA_MIS_INCIDENCIAS} className="font-semibold text-blue-900 underline">
                  Ver mis incidencias
                </Link>
              </p>
            )}

            {accion && (
              <CambiarEstadoCaso
                idIncidencia={detalle.incidencia.idIncidencia}
                estadoActual={detalle.estadoAtencion}
                accion={accion}
                onGuardado={alGuardar}
                onCerrar={() => setAccion(null)}
                onActualizar={() => {
                  setAccion(null);
                  recargar();
                }}
              />
            )}
          </>
        )}
      </EstadoDatos>
    </div>
  );
}

function Dato({ titulo, children }: { titulo: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-xs font-semibold text-slate-500">{titulo}</dt>
      <dd className="text-slate-900">{children}</dd>
    </div>
  );
}
