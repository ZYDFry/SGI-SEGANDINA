"use client";

import { useState, type FormEvent } from "react";
import Alerta from "@/components/Alerta";
import Boton from "@/components/Boton";
import CampoTexto, { describirCampo, ESTILO_CAMPO, EnvolturaCampo } from "@/components/CampoTexto";
import { bordeCampo } from "@/components/MensajeCampo";
import Modal from "@/components/Modal";
import MotivoDesactivado, { textoMotivo } from "@/components/MotivoDesactivado";
import SelectorBuscable, { type OpcionBuscable } from "@/components/SelectorBuscable";
import { errorDeApi } from "@/lib/api";
import { aIsoConOffset, aValorLocal, formatearFechaHora } from "@/lib/fechas";
import { crearCobertura } from "@/lib/servicios";
import type { VigilanteZona, Zona } from "@/lib/tipos";
import { useValidacion } from "@/lib/useValidacion";
import {
  COBERTURA_MAX_DIAS,
  MOTIVO_MAX,
  erroresDelServidor,
  validarCobertura,
  type CampoCobertura,
  type ReglaServidor,
} from "@/lib/validaciones";
import { nombreCompleto } from "../../personal/nombreCompleto";

const ORDEN: readonly CampoCobertura[] = ["idUsuario", "desde", "hasta", "motivo"];
// Nombre visible de cada campo, para el texto junto al botón desactivado (la zona es fija y no se muestra)
const ETIQUETAS: Record<CampoCobertura, string> = {
  idUsuario: "Vigilante",
  idZona: "Zona",
  desde: "Desde",
  hasta: "Hasta",
  motivo: "Motivo",
};
// Nombre del campo en AsignacionTemporalRequest → campo del formulario (la zona es fija: la de la pantalla)
const MAPA_SERVIDOR: Record<string, CampoCobertura> = {
  idUsuario: "idUsuario",
  idZona: "idUsuario",
  desde: "desde",
  hasta: "hasta",
  motivo: "motivo",
};
// Reglas de negocio del backend (400 sin detalles) que se muestran bajo su campo
const REGLAS_SERVIDOR: ReglaServidor<CampoCobertura>[] = [
  { contiene: "se cruza", campo: "desde" },
  { contiene: "está inactivo", campo: "idUsuario" },
  { contiene: "Solo se puede asignar", campo: "idUsuario" },
];

interface Props {
  /** Zona que se cubrirá (la de la pantalla). */
  zona: Zona;
  /** Vigilantes activos; se ofrecen los de otras zonas. */
  vigilantes: VigilanteZona[];
  onGuardado: (mensaje: string) => void;
  onCerrar: () => void;
}

/**
 * Cobertura temporal (RF-07): un vigilante activo de otra zona cubre esta zona entre "desde" y "hasta" por un motivo.
 * Su zona asignada no cambia: al pasar "hasta" vuelve solo a ella. Envía `POST /api/asignaciones-temporales`; los
 * avisos del backend (p. ej. una cobertura que se cruza con otra) aparecen bajo su campo.
 */
export default function AsignarCobertura({ zona, vigilantes, onGuardado, onCerrar }: Props) {
  const [idUsuario, setIdUsuario] = useState<number | null>(null);
  const [desde, setDesde] = useState(() => aValorLocal(new Date()));
  const [hasta, setHasta] = useState("");
  const [motivo, setMotivo] = useState("");
  const [enviando, setEnviando] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const validacion = useValidacion(
    validarCobertura({ idUsuario, idZona: zona.idZona, desde, hasta, motivo }),
    ORDEN,
  );

  const opciones: OpcionBuscable[] = vigilantes
    .filter((v) => v.estadoActivo && v.idZona !== zona.idZona)
    .map((v) => ({
      valor: v.idUsuario,
      etiqueta: nombreCompleto(v),
      detalle: v.cobertura
        ? `Cubre ${v.cobertura.nombreZona} hasta ${formatearFechaHora(v.cobertura.hasta)}`
        : v.nombreZona
          ? `Zona asignada: ${v.nombreZona}`
          : "Sin zona asignada",
    }));

  function cambiar(campo: CampoCobertura, asignar: (valor: string) => void) {
    return (valor: string) => {
      asignar(valor);
      validacion.alCambiar(campo);
    };
  }

  async function enviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    if (enviando || !validacion.intentarEnviar()) return;
    setError(null);
    setEnviando(true);
    try {
      const creada = await crearCobertura({
        idUsuario: idUsuario!,
        idZona: zona.idZona,
        desde: aIsoConOffset(desde),
        hasta: aIsoConOffset(hasta),
        motivo: motivo.trim(),
      });
      const cuando = creada.estado === "VIGENTE" ? "desde ahora" : `desde ${formatearFechaHora(creada.desde)}`;
      onGuardado(`${creada.nombreVigilante} cubrirá ${creada.nombreZona} ${cuando} hasta ${formatearFechaHora(creada.hasta)}.`);
    } catch (e) {
      const { campos, general } = erroresDelServidor(errorDeApi(e), MAPA_SERVIDOR, REGLAS_SERVIDOR);
      validacion.ponerErroresServidor(campos);
      setError(general);
    } finally {
      setEnviando(false);
    }
  }

  const propsMotivo = validacion.propsCampo("motivo");
  const errorMotivo = validacion.error("motivo");
  // Por qué el botón está desactivado (el primer aviso visible), como en los demás formularios
  const motivoBloqueo = enviando ? undefined : textoMotivo(validacion.primerErrorVisible(), ETIQUETAS);

  return (
    <Modal titulo="Asignar cobertura temporal" subtitulo={`Zona: ${zona.nombreZona}`} onCerrar={onCerrar} bloqueado={enviando}>
      <form onSubmit={enviar} noValidate className="space-y-4">
        {error && <Alerta tipo="error">{error}</Alerta>}
        {opciones.length === 0 ? (
          <Alerta tipo="aviso">No hay vigilantes activos en otras zonas.</Alerta>
        ) : (
          <SelectorBuscable
            titulo="Vigilante"
            campo="idUsuario"
            placeholder="Elige un vigilante"
            placeholderBusqueda="Buscar por nombre o zona…"
            opciones={opciones}
            valor={idUsuario}
            onCambio={(valor) => {
              setIdUsuario(valor);
              validacion.alCambiar("idUsuario");
            }}
            error={validacion.error("idUsuario")}
            onSalir={() => validacion.alSalir("idUsuario")}
            refPrimero={validacion.registrar("idUsuario")}
          />
        )}
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <CampoTexto
            etiqueta="Desde"
            type="datetime-local"
            props={validacion.propsCampo("desde")}
            valor={desde}
            onCambio={cambiar("desde", setDesde)}
            error={validacion.error("desde")}
          />
          <CampoTexto
            etiqueta="Hasta"
            type="datetime-local"
            min={desde || undefined}
            props={validacion.propsCampo("hasta")}
            valor={hasta}
            onCambio={cambiar("hasta", setHasta)}
            error={validacion.error("hasta")}
            ayuda={`Máximo ${COBERTURA_MAX_DIAS} días. A esa hora vuelve a su zona asignada.`}
          />
        </div>
        <EnvolturaCampo
          etiqueta="Motivo"
          campo="motivo"
          error={errorMotivo}
          ayuda={`${motivo.trim().length}/${MOTIVO_MAX} · p. ej. reemplazo por descanso médico`}
        >
          <textarea
            {...propsMotivo}
            aria-describedby={describirCampo(propsMotivo, true)}
            name="motivo"
            rows={3}
            maxLength={MOTIVO_MAX}
            value={motivo}
            onChange={(e) => cambiar("motivo", setMotivo)(e.target.value)}
            className={`${ESTILO_CAMPO} ${bordeCampo(!!errorMotivo)}`}
          />
        </EnvolturaCampo>
        <p className="text-sm text-slate-600">
          Su zona asignada no cambia y sus incidencias ya registradas tampoco. Mientras dure la cobertura solo podrá
          registrar en {zona.nombreZona}.
        </p>
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:items-center sm:justify-end">
          <Boton variante="secundario" onClick={onCerrar} disabled={enviando}>
            Cancelar
          </Boton>
          <Boton
            type="submit"
            disabled={enviando || opciones.length === 0 || validacion.hayErroresVisibles}
            title={motivoBloqueo}
            aria-describedby={motivoBloqueo ? "motivo-cobertura" : undefined}
          >
            {enviando ? "Guardando…" : "Asignar cobertura"}
          </Boton>
          {/* Último en el DOM: en el celular (columna invertida) queda encima de los botones; desde sm, a la izquierda. */}
          <MotivoDesactivado id="motivo-cobertura" texto={motivoBloqueo} className="sm:order-first sm:mr-auto sm:max-w-xs" />
        </div>
      </form>
    </Modal>
  );
}
