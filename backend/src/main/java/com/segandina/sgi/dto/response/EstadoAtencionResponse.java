package com.segandina.sgi.dto.response;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.segandina.sgi.model.EstadoAtencion;

/**
 * Estado de atención de un caso (RF-10), para el catálogo, las filas del historial y el detalle.
 *
 * @param codigo    valor guardado en la BD y usado en el filtro {@code estado} (p. ej. {@code EN_ATENCION})
 * @param nombre    texto en español (p. ej. "En atención")
 * @param orden     posición en el flujo, de 1 a 4
 * @param pendiente {@code true} si el caso en este estado cuenta como pendiente de atención
 */
public record EstadoAtencionResponse(String codigo, String nombre, int orden, boolean pendiente) {

	/**
	 * Convierte el enum en la respuesta.
	 *
	 * @param estado estado; puede ser {@code null}
	 * @return la respuesta, o {@code null} si {@code estado} es {@code null}
	 */
	public static EstadoAtencionResponse desde(EstadoAtencion estado) {
		if (estado == null) {
			return null;
		}
		return new EstadoAtencionResponse(estado.getCodigo(), estado.getEtiqueta(), estado.getOrden(),
				estado.isPendiente());
	}

	/**
	 * Todos los estados en el orden del flujo.
	 *
	 * @return los cuatro estados, de REGISTRADA a CERRADA
	 */
	public static List<EstadoAtencionResponse> todos() {
		return Arrays.stream(EstadoAtencion.values())
				.sorted(Comparator.comparingInt(EstadoAtencion::getOrden))
				.map(EstadoAtencionResponse::desde)
				.toList();
	}

}
