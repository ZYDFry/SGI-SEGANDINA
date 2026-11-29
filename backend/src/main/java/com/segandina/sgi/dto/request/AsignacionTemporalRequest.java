package com.segandina.sgi.dto.request;

import java.time.OffsetDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de {@code POST /api/asignaciones-temporales}: cobertura temporal de un Vigilante en otra zona (RF-07). Quién
 * la registra no viaja aquí: se toma del token.
 *
 * @param idUsuario Vigilante activo que cubre
 * @param idZona    zona activa que cubre, distinta de su zona base
 * @param desde     inicio de la vigencia; no en el pasado (se aceptan 2 minutos de desfase)
 * @param hasta     fin exclusivo de la vigencia; posterior a {@code desde} y a lo sumo 31 días después
 * @param motivo    motivo del reemplazo, de 10 a 300 caracteres sin contar los espacios de los extremos
 */
public record AsignacionTemporalRequest(
		@NotNull(message = "es obligatorio") Long idUsuario,
		@NotNull(message = "es obligatoria") Integer idZona,
		@NotNull(message = "es obligatoria") OffsetDateTime desde,
		@NotNull(message = "es obligatoria") OffsetDateTime hasta,
		@NotBlank(message = "es obligatorio")
		@Size(max = 300, message = "no debe superar los 300 caracteres") String motivo) {
}
