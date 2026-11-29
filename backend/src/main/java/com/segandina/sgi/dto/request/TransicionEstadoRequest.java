package com.segandina.sgi.dto.request;

import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.ResultadoResolucion;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de {@code POST /api/incidencias/{id}/estados} (RF-10, cambio de estado del caso). El usuario y el estado
 * anterior no viajan aquí: el usuario se toma del token y el estado anterior es el actual de la incidencia.
 *
 * @param estadoNuevo estado al que pasa el caso
 * @param comentario  qué se hizo, de 10 a 1000 caracteres sin contar los espacios de los extremos; al reabrir, el
 *                    motivo de la reapertura
 * @param resultado   obligatorio solo al pasar a {@code RESUELTA}; en cualquier otra transición debe omitirse
 */
public record TransicionEstadoRequest(
		@NotNull(message = "es obligatorio") EstadoAtencion estadoNuevo,
		@NotBlank(message = "es obligatorio")
		@Size(max = 1000, message = "no debe superar los 1000 caracteres") String comentario,
		ResultadoResolucion resultado) {
}
