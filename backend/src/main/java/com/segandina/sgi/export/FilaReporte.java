package com.segandina.sgi.export;

import java.time.OffsetDateTime;

import com.segandina.sgi.dto.response.IncidenciaHistorialResponse;
import com.segandina.sgi.model.ResultadoResolucion;

/**
 * Una fila del reporte de incidencias: los datos del historial más la resolución vigente del caso (RF-10).
 *
 * @param incidencia      datos de la incidencia, con su estado actual
 * @param fechaResolucion última vez que pasó a RESUELTA; {@code null} si su estado actual no es RESUELTA ni CERRADA
 *                        (nunca se resolvió o se reabrió)
 * @param resultado       resultado de esa resolución; {@code null} en los mismos casos
 */
public record FilaReporte(IncidenciaHistorialResponse incidencia, OffsetDateTime fechaResolucion,
		ResultadoResolucion resultado) {

	/**
	 * Fila sin resolución vigente.
	 *
	 * @param incidencia datos de la incidencia
	 * @return la fila con fecha de resolución y resultado vacíos
	 */
	public static FilaReporte sinResolucion(IncidenciaHistorialResponse incidencia) {
		return new FilaReporte(incidencia, null, null);
	}

}
