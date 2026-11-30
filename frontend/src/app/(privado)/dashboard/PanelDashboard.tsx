"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import ChipsFiltros, { textoEstado, textoFiltro } from "@/components/ChipsFiltros";
import EstadoDatos from "@/components/EstadoDatos";
import FiltrosIncidencia from "@/components/FiltrosIncidencia";
import GraficoAnillo from "@/components/graficos/GraficoAnillo";
import GraficoBarras from "@/components/graficos/GraficoBarras";
import GraficoSerie, { type TipoSerie } from "@/components/graficos/GraficoSerie";
import Tarjeta, { TarjetaKpi } from "@/components/Tarjeta";
import { compararConAnterior } from "@/lib/comparacion";
import { datosEstado } from "@/lib/estadosCaso";
import { formatearDia, formatearHora } from "@/lib/fechas";
import {
  DIMENSIONES,
  FILTRO_INICIAL,
  alternarFiltro,
  claveFiltro,
  consultaDesdeFiltro,
  filtroDesdeUrl,
  sinEstado,
  sinFiltro,
  type ClaveDimension,
} from "@/lib/filtrosUrl";
import { coloresGravedad } from "@/lib/gravedad";
import {
  type Catalogos,
  cargarCatalogosFiltro,
  obtenerCargaPorZona,
  obtenerDespliegue,
  obtenerGestion,
  obtenerKpis,
  obtenerPorTipo,
  obtenerPorZona,
  obtenerSerieTiempo,
} from "@/lib/servicios";
import type {
  Agrupacion,
  CargaZona,
  CodigoEstado,
  DespliegueZona,
  FiltroIncidencias,
  GestionKpis,
  Kpis,
} from "@/lib/tipos";
import { useConsulta } from "@/lib/useConsulta";
import { useFiltroUrl } from "@/lib/useFiltroUrl";
import { REFRESCO_MS, useRefresco } from "@/lib/useRefresco";

const AGRUPACIONES: { valor: Agrupacion; etiqueta: string }[] = [
  { valor: "DIA", etiqueta: "Día" },
  { valor: "SEMANA", etiqueta: "Semana" },
  { valor: "MES", etiqueta: "Mes" },
];

type Consulta<T> = ReturnType<typeof useConsulta<T>>;

/** Aplica o quita el filtro de una dimensión (clic en una barra, un sector o una tarjeta). */
type Alternar = (clave: ClaveDimension, id: number) => void;

/** Quita un filtro de dimensión o el de estado (aviso "Ver todo" o clic en un espacio vacío del gráfico). */
type Quitar = (clave: ClaveDimension | "estado") => void;

/**
 * Contenido del dashboard: filtros globales (periodo, zona, tipo, gravedad y estado actual) guardados en la URL,
 * barra de filtros activos (fija al desplazar en pantallas grandes), "Lo que ocurrió" (KPI, barras por zona, anillo
 * por tipo y serie por tiempo), "Atención de casos" (indicadores de gestión, RF-10) y despliegue por zona.
 *
 * Filtrado cruzado: un clic en una barra de zona, un sector del anillo o una tarjeta de gravedad aplica ese filtro
 * (o lo quita si ya estaba). Cada gráfico se consulta sin su propio filtro, para seguir mostrando todas sus
 * opciones con la elegida resaltada, y avisa en su encabezado los filtros que lo afectan ("Filtrado por … · Ver
 * todo"). Un filtro se quita con el "×" de su chip, con "Quitar filtros", con "Ver todo", con un clic en un espacio
 * vacío del gráfico, con Escape (todos) o con "Atrás" del navegador. Cada bloque consulta su endpoint por separado
 * (un error no afecta a los demás) y todo se refresca cada 60 s.
 */
export default function PanelDashboard() {
  const { filtro, consulta, aplicar } = useFiltroUrl();
  const catalogos = useConsulta(cargarCatalogosFiltro);
  const [tipoSerie, setTipoSerie] = useState<TipoSerie>("linea");
  // null = agrupación por defecto del backend según el largo del rango; se olvida al cambiar el periodo.
  const clavePeriodo = `${filtro.periodo}|${filtro.desde ?? ""}|${filtro.hasta ?? ""}`;
  const [agrupacionElegida, setAgrupacionElegida] = useState<{ periodo: string; valor: Agrupacion } | null>(null);
  const agrupacion = agrupacionElegida?.periodo === clavePeriodo ? agrupacionElegida.valor : null;

  // Cada gráfico ignora su propio filtro.
  const filtroZonas = useMemo(() => sinFiltro(filtro, "idZona"), [filtro]);
  const filtroTipos = useMemo(() => sinFiltro(filtro, "idTipoEvento"), [filtro]);
  const filtroNiveles = useMemo(() => sinFiltro(filtro, "idNivelGravedad"), [filtro]);
  const hayNivel = filtro.idNivelGravedad !== null;

  // Tarjetas de gravedad: KPI sin el filtro de gravedad. Si no hay gravedad elegida, es la misma consulta de los KPI.
  const kpisNiveles = useConsulta(useCallback(() => obtenerKpis(filtroNiveles), [filtroNiveles]));
  const kpisConNivel = useConsulta<Kpis | null>(
    useCallback(() => (hayNivel ? obtenerKpis(filtro) : Promise.resolve(null)), [filtro, hayNivel]),
  );
  const kpis: Consulta<Kpis | null> = hayNivel ? kpisConNivel : kpisNiveles;
  const porZona = useConsulta(useCallback(() => obtenerPorZona(filtroZonas), [filtroZonas]));
  const porTipo = useConsulta(useCallback(() => obtenerPorTipo(filtroTipos), [filtroTipos]));
  const serie = useConsulta(useCallback(() => obtenerSerieTiempo(filtro, agrupacion), [filtro, agrupacion]));
  const despliegue = useConsulta(obtenerDespliegue);
  // La tabla de carga, como los gráficos, ignora su propio filtro de zona y resalta la elegida.
  const carga = useConsulta(useCallback(() => obtenerCargaPorZona(filtroZonas), [filtroZonas]));
  // La gestión ignora el estado (ya es el desglose por estado): cambiarlo no repite la consulta.
  // Se memoiza por su clave (sin el estado) para que el objeto no cambie cuando solo cambia el estado.
  const claveGestion = claveFiltro(sinEstado(filtro));
  const filtroGestion = useMemo(() => filtroDesdeUrl(new URLSearchParams(claveGestion)), [claveGestion]);
  const gestion = useConsulta(useCallback(() => obtenerGestion(filtroGestion), [filtroGestion]));

  const { recargar: recargarNiveles } = kpisNiveles;
  const { recargar: recargarConNivel } = kpisConNivel;
  const { recargar: recargarZona } = porZona;
  const { recargar: recargarTipo } = porTipo;
  const { recargar: recargarSerie } = serie;
  const { recargar: recargarDespliegue } = despliegue;
  const { recargar: recargarCarga } = carga;
  const { recargar: recargarGestion } = gestion;
  const recargarTodo = useCallback(() => {
    recargarNiveles();
    recargarConNivel();
    recargarZona();
    recargarTipo();
    recargarSerie();
    recargarDespliegue();
    recargarCarga();
    recargarGestion();
  }, [
    recargarNiveles,
    recargarConNivel,
    recargarZona,
    recargarTipo,
    recargarSerie,
    recargarDespliegue,
    recargarCarga,
    recargarGestion,
  ]);
  useRefresco(recargarTodo);
  const actualizando = [kpisNiveles, kpisConNivel, porZona, porTipo, serie, despliegue, carga, gestion].some(
    (c) => c.actualizando,
  );

  const alternar = useCallback<Alternar>((clave, id) => aplicar(alternarFiltro(filtro, clave, id)), [aplicar, filtro]);
  const quitar = useCallback<Quitar>(
    (clave) => aplicar(clave === "estado" ? sinEstado(filtro) : sinFiltro(filtro, clave)),
    [aplicar, filtro],
  );
  const alternarEstado = useCallback(
    (estado: CodigoEstado) => aplicar({ ...filtro, estado: filtro.estado === estado ? null : estado }),
    [aplicar, filtro],
  );
  const contenedor = useRef<HTMLDivElement>(null);

  // Escape quita todos los filtros si el foco está en el dashboard (o en el body, donde queda tras un clic en un
  // gráfico). No actúa dentro de campos y selectores, que usan Escape para lo suyo.
  useEffect(() => {
    if (!consulta) return;
    const alPulsar = (evento: KeyboardEvent) => {
      if (evento.key !== "Escape" || evento.defaultPrevented) return;
      const foco = document.activeElement;
      if (foco instanceof HTMLInputElement || foco instanceof HTMLSelectElement || foco instanceof HTMLTextAreaElement) return;
      if (foco && foco !== document.body && !contenedor.current?.contains(foco)) return;
      aplicar(FILTRO_INICIAL);
    };
    document.addEventListener("keydown", alPulsar);
    return () => document.removeEventListener("keydown", alPulsar);
  }, [aplicar, consulta]);

  return (
    <div ref={contenedor} className="space-y-5">
      <section className="space-y-3 rounded-2xl bg-white p-4 shadow-sm sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div>
            <h1 className="text-2xl font-bold text-blue-900">Dashboard gerencial</h1>
            <p className="text-sm text-slate-500">
              {kpis.datos
                ? `Periodo: ${formatearDia(kpis.datos.desde)} al ${formatearDia(kpis.datos.hasta)}`
                : "Periodo: —"}
            </p>
            <p className="mt-1 text-sm text-slate-600">
              Haz clic en un gráfico para filtrar. Quita los filtros con × o con Quitar filtros.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-3 text-xs text-slate-500">
            <span aria-live="polite">
              {actualizando
                ? "Actualizando…"
                : kpis.actualizadoEn
                  ? `Actualizado ${formatearHora(kpis.actualizadoEn)} · cada ${REFRESCO_MS / 1000} s`
                  : null}
            </span>
            <button
              type="button"
              onClick={recargarTodo}
              className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
            >
              Actualizar
            </button>
            <Link
              href={consulta ? `/historial?${consulta}` : "/historial"}
              className="rounded-lg bg-blue-900 px-3 py-1.5 text-sm font-semibold text-white hover:bg-blue-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-900"
            >
              Ver en historial
            </Link>
          </div>
        </div>
        <FiltrosIncidencia valor={filtro} onCambio={aplicar} catalogos={catalogos} sinQuitar />
      </section>

      {/* Barra de filtros activos justo encima de los gráficos; fija al desplazar en pantallas grandes. */}
      <div
        data-testid="barra-filtros"
        className="rounded-2xl bg-white/95 px-4 py-2 shadow-sm ring-1 ring-slate-200 backdrop-blur lg:sticky lg:top-2 lg:z-20"
      >
        <ChipsFiltros filtro={filtro} catalogos={catalogos.datos} onCambio={aplicar} />
      </div>

      <div>
        <h2 className="text-xl font-bold text-blue-900">Lo que ocurrió</h2>
        <p className="text-sm text-slate-500">Cuántas incidencias hubo en el periodo, en cualquier estado de atención.</p>
      </div>

      <SeccionIndicadores kpis={kpis} kpisNiveles={kpisNiveles} despliegue={despliegue} filtro={filtro} alternar={alternar} />

      <div className="grid grid-cols-1 gap-5 xl:grid-cols-2">
        <Tarjeta
          titulo="Incidencias por zona"
          acciones={<AvisoFiltro filtro={filtro} propia="idZona" catalogos={catalogos.datos} quitar={quitar} />}
        >
          <EstadoDatos
            cargando={porZona.cargando}
            error={porZona.error}
            vacio={porZona.datos?.length === 0}
            onReintentar={porZona.recargar}
          >
            {porZona.datos && (
              <GraficoBarras
                titulo="Incidencias por zona"
                datos={porZona.datos}
                seleccionado={filtro.idZona}
                onElegir={(id) => alternar("idZona", id)}
                onQuitar={() => quitar("idZona")}
              />
            )}
          </EstadoDatos>
        </Tarjeta>

        <Tarjeta
          titulo="Incidencias por tipo de evento"
          acciones={<AvisoFiltro filtro={filtro} propia="idTipoEvento" catalogos={catalogos.datos} quitar={quitar} />}
        >
          <EstadoDatos
            cargando={porTipo.cargando}
            error={porTipo.error}
            vacio={porTipo.datos?.length === 0}
            onReintentar={porTipo.recargar}
          >
            {porTipo.datos && (
              <GraficoAnillo
                titulo="Incidencias por tipo de evento"
                datos={porTipo.datos}
                seleccionado={filtro.idTipoEvento}
                onElegir={(id) => alternar("idTipoEvento", id)}
                onQuitar={() => quitar("idTipoEvento")}
              />
            )}
          </EstadoDatos>
        </Tarjeta>
      </div>

      <Tarjeta
        titulo="Incidencias en el tiempo"
        acciones={
          <div className="flex flex-wrap items-center gap-2">
            <AvisoFiltro filtro={filtro} catalogos={catalogos.datos} quitar={quitar} />
            <Segmentado
              etiqueta="Agrupación"
              opciones={AGRUPACIONES}
              valor={agrupacion ?? serie.datos?.agrupacion ?? null}
              onCambio={(valor) => setAgrupacionElegida({ periodo: clavePeriodo, valor })}
            />
            <Segmentado
              etiqueta="Tipo de gráfico"
              opciones={[
                { valor: "linea", etiqueta: "Línea" },
                { valor: "barras", etiqueta: "Barras" },
              ]}
              valor={tipoSerie}
              onCambio={setTipoSerie}
            />
          </div>
        }
      >
        <EstadoDatos
          cargando={serie.cargando}
          error={serie.error}
          vacio={!!serie.datos && serie.datos.puntos.every((p) => p.total === 0)}
          onReintentar={serie.recargar}
        >
          {serie.datos && <GraficoSerie titulo="Incidencias en el tiempo" serie={serie.datos} tipo={tipoSerie} />}
        </EstadoDatos>
      </Tarjeta>

      <SeccionAtencionCasos gestion={gestion} filtro={filtro} alternarEstado={alternarEstado} />

      <SeccionCarga carga={carga} filtro={filtro} catalogos={catalogos.datos} quitar={quitar} />
    </div>
  );
}

interface PropsAviso {
  filtro: FiltroIncidencias;
  /** Dimensión del propio gráfico: no se avisa porque el gráfico la ignora (la muestra resaltada). */
  propia?: ClaveDimension;
  catalogos: Catalogos | null;
  quitar: Quitar;
}

/**
 * Aviso en el encabezado de un gráfico con los filtros que cambian sus datos: "Filtrado por Zona: Sur · Ver todo",
 * uno por filtro. "Ver todo" quita ese filtro. No muestra nada si el gráfico no está filtrado.
 */
function AvisoFiltro({ filtro, propia, catalogos, quitar }: PropsAviso) {
  const activos: { clave: ClaveDimension | "estado"; texto: string }[] = DIMENSIONES.filter(
    ({ clave }) => clave !== propia && filtro[clave] !== null,
  ).map(({ clave }) => ({ clave, texto: textoFiltro(clave, filtro[clave]!, catalogos) }));
  if (filtro.estado) activos.push({ clave: "estado", texto: textoEstado(filtro.estado) });
  if (activos.length === 0) return null;
  return (
    <ul className="flex flex-wrap gap-x-3 gap-y-1 text-xs text-slate-600" aria-label="Filtros de este gráfico">
      {activos.map(({ clave, texto }) => {
        return (
          <li key={clave} data-aviso={clave} className="rounded-md bg-amber-50 px-2 py-0.5 ring-1 ring-amber-200">
            Filtrado por <span className="font-semibold text-slate-800">{texto}</span> ·{" "}
            <button
              type="button"
              onClick={() => quitar(clave)}
              aria-label={`Ver todo: quitar filtro ${texto}`}
              className="font-semibold text-blue-900 underline hover:text-blue-700 focus-visible:outline-2 focus-visible:outline-blue-900"
            >
              Ver todo
            </button>
          </li>
        );
      })}
    </ul>
  );
}

interface PropsIndicadores {
  /** KPI con todos los filtros (hoy y periodo). */
  kpis: Consulta<Kpis | null>;
  /** KPI sin el filtro de gravedad: alimenta las tarjetas por nivel. */
  kpisNiveles: Consulta<Kpis>;
  despliegue: Consulta<DespliegueZona[]>;
  filtro: FiltroIncidencias;
  alternar: Alternar;
}

/** Ruta de la pantalla de una zona con los filtros vigentes (sin la zona, que va en la ruta). */
function rutaZona(idZona: number, filtro: FiltroIncidencias): string {
  const consulta = consultaDesdeFiltro(sinFiltro(filtro, "idZona"));
  return consulta ? `/despliegue/${idZona}?${consulta}` : `/despliegue/${idZona}`;
}

const COLOR_TENDENCIA = { sube: "text-red-600", sinBase: "text-red-600", baja: "text-green-700", igual: "text-slate-500" };

/** KPI generales y tarjetas por nivel de gravedad (filtran al hacer clic). */
function SeccionIndicadores({ kpis, kpisNiveles, despliegue, filtro, alternar }: PropsIndicadores) {
  const totalVigilantes = despliegue.datos?.reduce((suma, z) => suma + z.vigilantesActivos, 0) ?? null;
  const zonasSinVigilantes = despliegue.datos?.filter((z) => z.vigilantesActivos === 0).length ?? 0;
  const error = kpis.error ?? kpisNiveles.error;
  const elegido = filtro.idNivelGravedad;
  const comparacion = kpis.datos
    ? compararConAnterior(kpis.datos.incidenciasPeriodo, kpis.datos.incidenciasPeriodoAnterior)
    : null;

  if (error) {
    return (
      <section className="rounded-2xl bg-white p-4 shadow-sm">
        <EstadoDatos
          cargando={false}
          error={error}
          vacio={false}
          onReintentar={() => {
            kpis.recargar();
            kpisNiveles.recargar();
          }}
        >
          {null}
        </EstadoDatos>
      </section>
    );
  }

  return (
    <>
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <TarjetaKpi etiqueta="Incidencias de hoy" valor={kpis.datos?.incidenciasHoy ?? null} cargando={kpis.cargando} />
        <TarjetaKpi
          etiqueta="Incidencias del periodo"
          valor={kpis.datos?.incidenciasPeriodo ?? null}
          cargando={kpis.cargando}
          detalle={kpis.datos ? `${formatearDia(kpis.datos.desde)} al ${formatearDia(kpis.datos.hasta)}` : undefined}
          extra={
            comparacion &&
            kpis.datos && (
              <p
                data-comparacion={comparacion.tendencia}
                title={`Periodo anterior: ${formatearDia(kpis.datos.desdeAnterior)} al ${formatearDia(kpis.datos.hastaAnterior)} · ${kpis.datos.incidenciasPeriodoAnterior} incidencias`}
                className={`mt-1 truncate text-xs font-semibold ${COLOR_TENDENCIA[comparacion.tendencia]}`}
              >
                {comparacion.texto}
              </p>
            )
          }
        />
        <TarjetaKpi
          etiqueta="Vigilantes desplegados"
          valor={despliegue.error ? "!" : totalVigilantes}
          cargando={despliegue.cargando}
          href={filtro.idZona !== null ? rutaZona(filtro.idZona, filtro) : "#despliegue"}
          alerta={zonasSinVigilantes > 0 || !!despliegue.error}
          color={zonasSinVigilantes > 0 ? "#dc2626" : undefined}
          detalle={
            despliegue.error
              ? "No se pudo cargar el despliegue"
              : despliegue.datos
                ? `${despliegue.datos.length} zonas activas${zonasSinVigilantes ? ` · ${zonasSinVigilantes} sin vigilantes` : ""}`
                : undefined
          }
        />
      </div>
      {kpisNiveles.datos && (
        <div role="group" aria-label="Filtrar por gravedad" className="grid grid-cols-2 gap-3 lg:grid-cols-4">
          {kpisNiveles.datos.porGravedad.map((nivel) => (
            <TarjetaKpi
              key={nivel.idNivelGravedad}
              etiqueta={`Gravedad ${nivel.nombreNivel}`}
              valor={nivel.total}
              color={coloresGravedad(nivel.orden).hex}
              alerta={nivel.orden >= 4 && nivel.total > 0}
              onElegir={() => alternar("idNivelGravedad", nivel.idNivelGravedad)}
              seleccionada={elegido === nivel.idNivelGravedad}
              atenuada={elegido !== null && elegido !== nivel.idNivelGravedad}
            />
          ))}
        </div>
      )}
    </>
  );
}

/** Horas con 1 decimal ("3.5 h", formato es-PE); desde 48 h, en días ("2.4 días"). `null` = sin datos. */
function formatearHoras(horas: number | null): string | null {
  if (horas === null) return null;
  if (horas >= 48) return `${(horas / 24).toLocaleString("es-PE", { maximumFractionDigits: 1 })} días`;
  return `${horas.toLocaleString("es-PE", { maximumFractionDigits: 1 })} h`;
}

interface PropsAtencion {
  gestion: Consulta<GestionKpis>;
  filtro: FiltroIncidencias;
  alternarEstado: (estado: CodigoEstado) => void;
}

/**
 * "Atención de casos" (RF-10), separada de "Lo que ocurrió": `GET /api/dashboard/gestion`. La foto actual (pendientes,
 * registradas sin atender, en atención, resueltas sin cerrar y la antigüedad de los pendientes) cuenta los casos de
 * cualquier fecha con la zona, la gravedad y el tipo elegidos; los cierres, las reaperturas y los tiempos son del
 * periodo. Las tarjetas de cada estado aplican o quitan el filtro "Estado actual". La sección no usa ese filtro.
 */
function SeccionAtencionCasos({ gestion, filtro, alternarEstado }: PropsAtencion) {
  const datos = gestion.datos;
  const tarjetaEstado = (estado: CodigoEstado, etiqueta: string, valor: number | null, detalle: string) => (
    <TarjetaKpi
      etiqueta={etiqueta}
      valor={valor}
      cargando={gestion.cargando}
      detalle={detalle}
      color={datosEstado(estado).hex}
      onElegir={() => alternarEstado(estado)}
      seleccionada={filtro.estado === estado}
      atenuada={filtro.estado !== null && filtro.estado !== estado}
    />
  );

  return (
    <section aria-labelledby="titulo-atencion" data-testid="atencion-casos" className="space-y-3">
      <div>
        <h2 id="titulo-atencion" className="text-xl font-bold text-blue-900">
          Atención de casos
        </h2>
        <p className="text-sm text-slate-500">
          En qué estado están hoy los casos y cuánto tardan en atenderse. Gestionar un caso no cambia el volumen de
          &quot;Lo que ocurrió&quot;. Los tiempos se miden desde que se registró cada caso. Haz clic en un estado para
          filtrar el panel.
        </p>
        {filtro.estado && (
          <p data-testid="aviso-gestion-estado" className="mt-1 text-xs text-amber-800">
            Esta sección no usa el filtro de estado actual: muestra todos los estados.
          </p>
        )}
      </div>
      {gestion.error ? (
        <div className="rounded-2xl bg-white p-4 shadow-sm">
          <EstadoDatos cargando={false} error={gestion.error} vacio={false} onReintentar={gestion.recargar}>
            {null}
          </EstadoDatos>
        </div>
      ) : (
        <>
          <div role="group" aria-label="Filtrar por estado actual" className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <TarjetaKpi
              etiqueta="Pendientes ahora"
              valor={datos?.pendientesAhora ?? null}
              cargando={gestion.cargando}
              detalle="De cualquier fecha"
              alerta={!!datos && datos.pendientesAhora > 0}
            />
            {tarjetaEstado("REGISTRADA", "Registradas sin atender", datos?.registradasSinAtender ?? null, "Nadie las tomó aún")}
            {tarjetaEstado("EN_ATENCION", "En atención", datos?.enAtencion ?? null, "Alguien las está atendiendo")}
            {tarjetaEstado("RESUELTA", "Resueltas sin cerrar", datos?.resueltasSinCerrar ?? null, "Falta el cierre definitivo")}
          </div>
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-5">
            <TarjetaKpi
              etiqueta="Cerradas en el periodo"
              valor={datos?.cerradasEnPeriodo ?? null}
              cargando={gestion.cargando}
            />
            <TarjetaKpi
              etiqueta="Reaperturas en el periodo"
              valor={datos?.reaperturasEnPeriodo ?? null}
              cargando={gestion.cargando}
              detalle={
                datos && datos.tasaReapertura !== null
                  ? `Tasa de reapertura: ${(datos.tasaReapertura * 100).toLocaleString("es-PE", { maximumFractionDigits: 1 })} %`
                  : "Tasa de reapertura: —"
              }
            />
            <TarjetaKpi
              etiqueta="Hasta la primera atención"
              valor={datos ? (formatearHoras(datos.medianaHorasPrimeraAtencion) ?? "—") : null}
              cargando={gestion.cargando}
              detalle="Mediana"
            />
            <TarjetaKpi
              etiqueta="Hasta la resolución"
              valor={datos ? (formatearHoras(datos.medianaHorasResolucion) ?? "—") : null}
              cargando={gestion.cargando}
              detalle="Mediana"
            />
            <TarjetaKpi
              etiqueta="Resolución promedio"
              valor={datos ? (formatearHoras(datos.promedioHorasResolucion) ?? "—") : null}
              cargando={gestion.cargando}
              detalle="Promedio"
            />
          </div>
          <Tarjeta titulo="Antigüedad de los pendientes">
            <EstadoDatos
              cargando={gestion.cargando}
              error={null}
              vacio={!!datos && datos.pendientesAhora === 0}
              mensajeVacio="No hay casos pendientes."
              onReintentar={gestion.recargar}
            >
              {datos && (
                <GraficoBarras
                  titulo="Antigüedad de los pendientes"
                  categoria="Antigüedad"
                  datos={datos.antiguedadPendientes.map((t, i) => ({ id: i + 1, nombre: t.etiqueta, total: t.total }))}
                />
              )}
            </EstadoDatos>
          </Tarjeta>
        </>
      )}
    </section>
  );
}

type ColumnaCarga = "nombreZona" | "vigilantesActivos" | "incidencias" | "incidenciasPorVigilante";

const COLUMNAS_CARGA: { clave: ColumnaCarga; etiqueta: string; numerica: boolean }[] = [
  { clave: "nombreZona", etiqueta: "Zona", numerica: false },
  { clave: "vigilantesActivos", etiqueta: "Vigilantes activos", numerica: true },
  { clave: "incidencias", etiqueta: "Incidencias", numerica: true },
  { clave: "incidenciasPorVigilante", etiqueta: "Inc. por vigilante", numerica: true },
];

interface PropsCarga {
  carga: Consulta<CargaZona[]>;
  filtro: FiltroIncidencias;
  catalogos: Catalogos | null;
  quitar: Quitar;
}

/**
 * Despliegue y carga por zona (RF-07): vigilantes activos, incidencias del periodo e incidencias por vigilante.
 * Ordenable por cualquier columna (por defecto, el orden de la API: la zona más cargada primero). Cada zona enlaza a
 * su pantalla de despliegue, donde se reasigna personal.
 */
function SeccionCarga({ carga, filtro, catalogos, quitar }: PropsCarga) {
  const [orden, setOrden] = useState<{ columna: ColumnaCarga; asc: boolean } | null>(null);

  const filas = useMemo(() => {
    const datos = carga.datos ?? [];
    if (!orden) return datos;
    const { columna, asc } = orden;
    return [...datos].sort((a, b) => {
      const va = a[columna];
      const vb = b[columna];
      // Sin vigilantes (null) se ordena como la carga más alta: es la zona que más necesita personal
      const comparacion =
        typeof va === "string" && typeof vb === "string"
          ? va.localeCompare(vb, "es")
          : (va === null ? Infinity : (va as number)) - (vb === null ? Infinity : (vb as number));
      return asc ? comparacion : -comparacion;
    });
  }, [carga.datos, orden]);

  function ordenarPor(columna: ColumnaCarga) {
    setOrden((actual) =>
      actual?.columna === columna ? { columna, asc: !actual.asc } : { columna, asc: columna === "nombreZona" },
    );
  }

  return (
    <div id="despliegue" className="scroll-mt-24">
      <Tarjeta
        titulo="Despliegue y carga por zona"
        acciones={<AvisoFiltro filtro={filtro} propia="idZona" catalogos={catalogos} quitar={quitar} />}
      >
        <p className="mb-2 text-xs text-slate-500">
          Vigilantes activos asignados hoy frente a las incidencias del periodo. Elige una zona para ver su personal y
          reasignarlo.
        </p>
        <EstadoDatos
          cargando={carga.cargando}
          error={carga.error}
          vacio={carga.datos?.length === 0}
          mensajeVacio="No hay zonas activas."
          onReintentar={carga.recargar}
        >
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <caption className="sr-only">Carga por zona; los encabezados ordenan la tabla</caption>
              <thead className="border-b border-slate-200 text-slate-500">
                <tr>
                  {COLUMNAS_CARGA.map(({ clave, etiqueta, numerica }) => {
                    const activa = orden?.columna === clave;
                    return (
                      <th
                        key={clave}
                        scope="col"
                        aria-sort={activa ? (orden.asc ? "ascending" : "descending") : "none"}
                        className={`py-2 font-semibold ${numerica ? "text-right" : "pr-4"}`}
                      >
                        <button
                          type="button"
                          onClick={() => ordenarPor(clave)}
                          className="inline-flex items-center gap-1 hover:text-blue-900 focus-visible:outline-2 focus-visible:outline-blue-900"
                        >
                          {etiqueta}
                          <span aria-hidden="true">{activa ? (orden.asc ? "▲" : "▼") : "↕"}</span>
                        </button>
                      </th>
                    );
                  })}
                </tr>
              </thead>
              <tbody>
                {filas.map((zona) => {
                  const elegida = filtro.idZona === zona.idZona;
                  return (
                    <tr
                      key={zona.idZona}
                      data-zona={zona.idZona}
                      className={`border-b border-slate-100 last:border-0 ${elegida ? "bg-blue-50" : ""}`}
                    >
                      <td className="py-2 pr-4">
                        <Link
                          href={rutaZona(zona.idZona, filtro)}
                          className="font-semibold text-blue-900 underline hover:text-blue-700 focus-visible:outline-2 focus-visible:outline-blue-900"
                        >
                          {zona.nombreZona}
                        </Link>
                      </td>
                      <td className="py-2 text-right">
                        {zona.vigilantesActivos === 0 ? (
                          <span className="font-semibold text-red-600">0 · Sin vigilantes</span>
                        ) : (
                          <span className="font-semibold text-slate-900">{zona.vigilantesActivos}</span>
                        )}
                        {zona.vigilantesEnCobertura > 0 && (
                          <span className="block text-xs text-amber-700">
                            {zona.vigilantesEnCobertura} en cobertura temporal
                          </span>
                        )}
                      </td>
                      <td className="py-2 text-right text-slate-900">{zona.incidencias}</td>
                      <td className="py-2 text-right text-slate-900">
                        {zona.incidenciasPorVigilante === null
                          ? "—"
                          : zona.incidenciasPorVigilante.toLocaleString("es-PE", { maximumFractionDigits: 2 })}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </EstadoDatos>
      </Tarjeta>
    </div>
  );
}

interface PropsSegmentado<V extends string> {
  etiqueta: string;
  opciones: { valor: V; etiqueta: string }[];
  valor: V | null;
  onCambio: (valor: V) => void;
}

/** Grupo pequeño de botones excluyentes (agrupación y tipo de gráfico). */
function Segmentado<V extends string>({ etiqueta, opciones, valor, onCambio }: PropsSegmentado<V>) {
  return (
    <div role="radiogroup" aria-label={etiqueta} className="inline-flex overflow-hidden rounded-lg border border-slate-300">
      {opciones.map((opcion) => {
        const marcada = opcion.valor === valor;
        return (
          <button
            key={opcion.valor}
            type="button"
            role="radio"
            aria-checked={marcada}
            onClick={() => onCambio(opcion.valor)}
            className={`px-3 py-1 text-xs font-semibold ${
              marcada ? "bg-blue-900 text-white" : "bg-white text-slate-700 hover:bg-slate-50"
            }`}
          >
            {opcion.etiqueta}
          </button>
        );
      })}
    </div>
  );
}
