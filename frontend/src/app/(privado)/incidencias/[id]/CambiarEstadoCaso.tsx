"use client";

import { useState, type FormEvent } from "react";
import Alerta from "@/components/Alerta";
import Boton from "@/components/Boton";
import { describirCampo, ESTILO_CAMPO, EnvolturaCampo } from "@/components/CampoTexto";
import { bordeCampo } from "@/components/MensajeCampo";
import Modal from "@/components/Modal";
import MotivoDesactivado, { textoMotivo } from "@/components/MotivoDesactivado";
import SelectorRapido from "@/components/SelectorRapido";
import { errorDeApi } from "@/lib/api";
import { etiquetaAccion } from "@/lib/estadosCaso";
import { cambiarEstadoCaso } from "@/lib/servicios";
import type { AccionCaso, DetalleCaso, EstadoAtencion } from "@/lib/tipos";
import { useValidacion } from "@/lib/useValidacion";
import { COMENTARIO_MAX, erroresDelServidor, validarTransicion, type CampoTransicion } from "@/lib/validaciones";

const ORDEN: readonly CampoTransicion[] = ["resultado", "comentario"];
// Nombre del campo en TransicionEstadoRequest → campo del formulario
const MAPA_SERVIDOR: Record<string, CampoTransicion> = { comentario: "comentario", resultado: "resultado" };

interface Props {
  idIncidencia: number;
  estadoActual: EstadoAtencion;
  /** Acción elegida, de `accionesPermitidas`. */
  accion: AccionCaso;
  onGuardado: (detalle: DetalleCaso) => void;
  onCerrar: () => void;
  /** Vuelve a leer el caso (cuando otro usuario lo cambió mientras tanto). */
  onActualizar: () => void;
}

/**
 * Modal de una acción del caso (RF-10): "Atender", "Resolver", "Cerrar" o "Reabrir". Pide el comentario (al reabrir,
 * el motivo) de 10 a 1000 caracteres y, al resolver, el resultado; los avisos van debajo de cada campo con las
 * mismas reglas del backend. Envía `POST /api/incidencias/{id}/estados`. Si el caso cambió entre medio (otro usuario
 * lo atendió), el rechazo del backend se muestra arriba con "Actualizar caso".
 */
export default function CambiarEstadoCaso({ idIncidencia, estadoActual, accion, onGuardado, onCerrar, onActualizar }: Props) {
  const [comentario, setComentario] = useState("");
  const [resultado, setResultado] = useState<string | null>(null);
  const [enviando, setEnviando] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const etiquetaComentario = accion.esReapertura ? "Motivo de la reapertura" : "Comentario";
  const validacion = useValidacion(validarTransicion({ comentario, resultado }, accion), ORDEN);

  async function enviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault();
    if (enviando || !validacion.intentarEnviar()) return;
    setError(null);
    setEnviando(true);
    try {
      const detalle = await cambiarEstadoCaso(idIncidencia, {
        estadoNuevo: accion.estadoNuevo.codigo,
        comentario: comentario.trim(),
        ...(accion.requiereResultado && resultado ? { resultado } : {}),
      });
      onGuardado(detalle);
    } catch (e) {
      const { campos, general } = erroresDelServidor(errorDeApi(e), MAPA_SERVIDOR);
      validacion.ponerErroresServidor(campos);
      setError(general);
    } finally {
      setEnviando(false);
    }
  }

  const props = validacion.propsCampo("comentario");
  const errorComentario = validacion.error("comentario");
  const motivoBloqueo = enviando
    ? undefined
    : textoMotivo(validacion.primerErrorVisible(), { comentario: etiquetaComentario, resultado: "Resultado" });
  const opciones = accion.resultados.map((r, i) => ({ valor: i + 1, etiqueta: r.nombre }));
  const elegido = accion.resultados.findIndex((r) => r.codigo === resultado);

  return (
    <Modal
      titulo={`${etiquetaAccion(accion)} caso N.° ${idIncidencia}`}
      subtitulo={`De ${estadoActual.nombre} a ${accion.estadoNuevo.nombre}`}
      onCerrar={onCerrar}
      bloqueado={enviando}
    >
      <form onSubmit={enviar} noValidate className="space-y-4">
        {error && (
          <Alerta tipo="error">
            <p>{error}</p>
            <button type="button" onClick={onActualizar} className="mt-1 font-semibold underline">
              Actualizar caso
            </button>
          </Alerta>
        )}
        {accion.requiereResultado && (
          <SelectorRapido
            titulo="Resultado"
            campo="resultado"
            opciones={opciones}
            valor={elegido >= 0 ? elegido + 1 : null}
            onCambio={(valor) => {
              setResultado(accion.resultados[valor - 1]?.codigo ?? null);
              validacion.alCambiar("resultado");
            }}
            error={validacion.error("resultado")}
            onSalir={() => validacion.alSalir("resultado")}
            refPrimero={validacion.registrar("resultado")}
          />
        )}
        <EnvolturaCampo
          etiqueta={etiquetaComentario}
          campo="comentario"
          error={errorComentario}
          ayuda={`${comentario.length}/${COMENTARIO_MAX} · ${
            accion.esReapertura ? "por qué se reabre el caso" : "qué se hizo o se decidió"
          }`}
        >
          <textarea
            {...props}
            aria-describedby={describirCampo(props, true)}
            name="comentario"
            rows={4}
            value={comentario}
            onChange={(e) => {
              setComentario(e.target.value);
              validacion.alCambiar("comentario");
            }}
            className={`${ESTILO_CAMPO} ${bordeCampo(!!errorComentario)}`}
          />
        </EnvolturaCampo>
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:items-center sm:justify-end">
          <Boton variante="secundario" onClick={onCerrar} disabled={enviando}>
            Cancelar
          </Boton>
          <Boton
            type="submit"
            disabled={enviando || validacion.hayErroresVisibles}
            title={motivoBloqueo}
            aria-describedby={motivoBloqueo ? "motivo-transicion" : undefined}
          >
            {enviando ? "Guardando…" : etiquetaAccion(accion)}
          </Boton>
          <MotivoDesactivado id="motivo-transicion" texto={motivoBloqueo} className="sm:order-first sm:mr-auto sm:max-w-xs" />
        </div>
      </form>
    </Modal>
  );
}
