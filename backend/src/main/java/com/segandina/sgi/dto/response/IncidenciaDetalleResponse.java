package com.segandina.sgi.dto.response;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.Incidencia;
import com.segandina.sgi.model.IncidenciaEstado;
import com.segandina.sgi.model.ResultadoResolucion;

/**
 * Detalle de una incidencia con su gestión (RF-10): el hecho, el estado actual, las transiciones que el usuario
 * puede hacer desde ese estado y el historial de estados.
 *
 * @param incidencia         datos del hecho, como en el historial (incluye el estado actual)
 * @param estadoAtencion     estado actual del caso
 * @param accionesPermitidas transiciones posibles desde el estado actual para quien consulta; vacía si su rol no
 *                           cambia estados (Vigilante)
 * @param historialEstados   cambios de estado del más antiguo al más reciente; el primero es el registro inicial
 */
public record IncidenciaDetalleResponse(IncidenciaHistorialResponse incidencia, EstadoAtencionResponse estadoAtencion,
		List<Accion> accionesPermitidas, List<CambioEstado> historialEstados) {

	/**
	 * Una transición permitida desde el estado actual.
	 *
	 * @param estadoNuevo       estado al que se pasaría
	 * @param esReapertura      {@code true} si devuelve a EN_ATENCION un caso resuelto o cerrado (el comentario es el
	 *                          motivo)
	 * @param requiereResultado {@code true} si hay que enviar un resultado (solo al resolver)
	 * @param resultados        resultados que se pueden elegir; vacía si no se pide resultado
	 */
	public record Accion(EstadoAtencionResponse estadoNuevo, boolean esReapertura, boolean requiereResultado,
			List<ResultadoResponse> resultados) {
	}

	/**
	 * Resultado de una resolución.
	 *
	 * @param codigo valor guardado (p. ej. {@code FALSA_ALARMA})
	 * @param nombre texto en español (p. ej. "Falsa alarma")
	 */
	public record ResultadoResponse(String codigo, String nombre) {

		/**
		 * Convierte el enum en la respuesta.
		 *
		 * @param resultado resultado; puede ser {@code null}
		 * @return la respuesta, o {@code null} si {@code resultado} es {@code null}
		 */
		public static ResultadoResponse desde(ResultadoResolucion resultado) {
			return resultado == null ? null : new ResultadoResponse(resultado.name(), resultado.getEtiqueta());
		}
	}

	/**
	 * Un cambio del historial de estados. No incluye el DNI de quien lo hizo.
	 *
	 * @param fechaHora      cuándo se hizo
	 * @param usuario        quién lo hizo (id y nombre completo)
	 * @param estadoAnterior estado del que partió; {@code null} en el registro inicial
	 * @param estadoNuevo    estado al que pasó
	 * @param comentario     comentario de la transición o motivo de la reapertura; {@code null} en el registro inicial
	 * @param resultado      resultado, solo al resolver
	 */
	public record CambioEstado(OffsetDateTime fechaHora, UsuarioCambio usuario, EstadoAtencionResponse estadoAnterior,
			EstadoAtencionResponse estadoNuevo, String comentario, ResultadoResponse resultado) {

		/**
		 * Construye el cambio desde la entidad, con su usuario ya cargado.
		 *
		 * @param cambio fila de {@code incidencia_estado}
		 * @return el cambio para la respuesta
		 */
		public static CambioEstado desde(IncidenciaEstado cambio) {
			IncidenciaHistorialResponse.Registrador autor = IncidenciaHistorialResponse.Registrador
					.desde(cambio.getUsuario());
			return new CambioEstado(cambio.getFechaHora(), new UsuarioCambio(autor.idUsuario(), autor.nombreCompleto()),
					EstadoAtencionResponse.desde(cambio.getEstadoAnterior()),
					EstadoAtencionResponse.desde(cambio.getEstadoNuevo()), cambio.getComentario(),
					ResultadoResponse.desde(cambio.getResultado()));
		}
	}

	/**
	 * Usuario que hizo un cambio de estado.
	 *
	 * @param idUsuario      id del usuario
	 * @param nombreCompleto nombres y apellidos
	 */
	public record UsuarioCambio(Long idUsuario, String nombreCompleto) {
	}

	/**
	 * Arma el detalle.
	 *
	 * @param incidencia     incidencia con zona, tipo, nivel y usuario cargados
	 * @param estadoActual   estado actual (se pasa aparte porque, justo después de un cambio, la entidad en memoria
	 *                       aún tiene el estado anterior: la copia la actualiza un trigger de la BD)
	 * @param puedeGestionar {@code true} si quien consulta puede cambiar estados (Supervisor o Administrador)
	 * @param historial      cambios de estado en orden cronológico
	 * @return el detalle
	 */
	public static IncidenciaDetalleResponse de(Incidencia incidencia, EstadoAtencion estadoActual,
			boolean puedeGestionar, List<IncidenciaEstado> historial) {
		IncidenciaHistorialResponse hecho = IncidenciaHistorialResponse.desde(incidencia);
		EstadoAtencionResponse estado = EstadoAtencionResponse.desde(estadoActual);
		hecho = new IncidenciaHistorialResponse(hecho.idIncidencia(), hecho.fechaHora(), hecho.fechaRegistro(),
				hecho.descripcion(), hecho.zona(), hecho.tipoEvento(), hecho.nivelGravedad(), hecho.usuario(), estado);
		List<Accion> acciones = !puedeGestionar ? List.of()
				: estadoActual.getTransicionesPermitidas().stream()
						.sorted((a, b) -> Integer.compare(a.getOrden(), b.getOrden()))
						.map(destino -> accion(estadoActual, destino))
						.toList();
		return new IncidenciaDetalleResponse(hecho, estado, acciones,
				historial.stream().map(CambioEstado::desde).toList());
	}

	private static Accion accion(EstadoAtencion actual, EstadoAtencion destino) {
		boolean resolver = destino == EstadoAtencion.RESUELTA;
		List<ResultadoResponse> resultados = resolver
				? Arrays.stream(ResultadoResolucion.values()).map(ResultadoResponse::desde).toList()
				: List.of();
		return new Accion(EstadoAtencionResponse.desde(destino), actual.esReapertura(destino), resolver, resultados);
	}

}
