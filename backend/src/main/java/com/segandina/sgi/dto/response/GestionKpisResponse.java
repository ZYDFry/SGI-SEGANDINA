package com.segandina.sgi.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Indicadores de la gestión del caso (RF-10) para el dashboard ({@code GET /api/dashboard/gestion}).
 * <p>
 * La foto actual ({@code pendientesAhora} a {@code resueltasSinCerrar} y {@code antiguedadPendientes}) cuenta todas
 * las incidencias de cualquier fecha que cumplen los filtros de zona, nivel y tipo. Los indicadores del periodo usan
 * además el rango. Ninguno aplica el filtro {@code estado}. Los tiempos se miden desde {@code fecha_registro} y se
 * redondean a 2 decimales; son {@code null} si no hay casos que medir.
 *
 * @param desde                       primer día del rango
 * @param hasta                       último día del rango
 * @param pendientesAhora             casos en REGISTRADA o EN_ATENCION
 * @param registradasSinAtender       casos en REGISTRADA
 * @param enAtencion                  casos en EN_ATENCION
 * @param resueltasSinCerrar          casos en RESUELTA
 * @param cerradasEnPeriodo           incidencias distintas que pasaron a CERRADA dentro del rango
 * @param reaperturasEnPeriodo        reaperturas (RESUELTA o CERRADA → EN_ATENCION) hechas dentro del rango
 * @param medianaHorasPrimeraAtencion mediana de horas hasta el primer EN_ATENCION, de las incidencias del rango
 * @param medianaHorasResolucion      mediana de horas hasta la primera RESUELTA, de las incidencias del rango
 * @param promedioHorasResolucion     promedio de horas hasta la primera RESUELTA, de las incidencias del rango
 * @param tasaReapertura              proporción (0 a 1, 4 decimales) de incidencias del rango resueltas alguna vez que
 *                                    se reabrieron; {@code null} si ninguna se resolvió
 * @param antiguedadPendientes        pendientes por antigüedad: menos de 24 h, 1 a 3 días, 3 a 7 días, más de 7 días
 */
public record GestionKpisResponse(LocalDate desde, LocalDate hasta, long pendientesAhora, long registradasSinAtender,
		long enAtencion, long resueltasSinCerrar, long cerradasEnPeriodo, long reaperturasEnPeriodo,
		Double medianaHorasPrimeraAtencion, Double medianaHorasResolucion, Double promedioHorasResolucion,
		Double tasaReapertura, List<TramoAntiguedad> antiguedadPendientes) {

	/**
	 * Pendientes de un tramo de antigüedad.
	 *
	 * @param tramo    código del tramo: {@code MENOS_24H}, {@code DE_1_A_3_DIAS}, {@code DE_3_A_7_DIAS} o
	 *                 {@code MAS_7_DIAS}
	 * @param etiqueta texto para el gráfico (p. ej. "1 a 3 días")
	 * @param total    pendientes en el tramo
	 */
	public record TramoAntiguedad(String tramo, String etiqueta, long total) {
	}

}
