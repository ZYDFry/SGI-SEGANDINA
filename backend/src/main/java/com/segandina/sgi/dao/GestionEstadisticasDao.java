package com.segandina.sgi.dao;

import java.time.OffsetDateTime;
import java.util.List;

import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.RangoFechas;

/**
 * Consultas agregadas de la gestión del caso (RF-10) para {@code GET /api/dashboard/gestion}, calculadas desde
 * {@code incidencia_estado} y la copia del estado actual en {@code incidencia}. Aplican solo los filtros de zona,
 * nivel y tipo que tengan valor; nunca el filtro {@code estado}, porque estos indicadores ya son el desglose por
 * estado. Implementación: {@link GestionEstadisticasDaoImpl}.
 */
public interface GestionEstadisticasDao {

	/**
	 * Foto actual de los casos, sin periodo: cuántos hay hoy en cada estado y la antigüedad de los pendientes
	 * (REGISTRADA y EN_ATENCION) contada desde {@code fecha_registro}.
	 *
	 * @param filtro filtros opcionales (solo zona, nivel y tipo)
	 * @param ahora  momento de referencia para la antigüedad
	 * @return los conteos (0 si no hay incidencias)
	 */
	FotoGestion fotoActual(IncidenciaFiltro filtro, OffsetDateTime ahora);

	/**
	 * Cambios de estado hechos dentro del rango ({@code incidencia_estado.fecha_hora}), de incidencias de cualquier
	 * fecha.
	 *
	 * @param rango  rango de días
	 * @param filtro filtros opcionales (solo zona, nivel y tipo)
	 * @return incidencias distintas cerradas en el rango y reaperturas (cambios de RESUELTA o CERRADA a EN_ATENCION)
	 */
	EventosGestion eventosEnRango(RangoFechas rango, IncidenciaFiltro filtro);

	/**
	 * Tiempos de cada incidencia ocurrida en el rango ({@code incidencia.fecha_hora}), para las medianas, el promedio
	 * y la tasa de reapertura. Usa las mismas definiciones que la vista {@code v_incidencia_analitica}.
	 *
	 * @param rango  rango de días
	 * @param filtro filtros opcionales (solo zona, nivel y tipo)
	 * @return una fila por incidencia del rango
	 */
	List<TiemposCaso> tiemposDeCasos(RangoFechas rango, IncidenciaFiltro filtro);

	/**
	 * Casos por estado actual y antigüedad de los pendientes.
	 *
	 * @param registradas        en REGISTRADA (sin atender)
	 * @param enAtencion         en EN_ATENCION
	 * @param resueltas          en RESUELTA (sin cerrar)
	 * @param pendientesMenos24h pendientes registrados hace menos de 24 horas
	 * @param pendientes1a3d     pendientes registrados hace entre 24 horas y 3 días
	 * @param pendientes3a7d     pendientes registrados hace entre 3 y 7 días
	 * @param pendientesMas7d    pendientes registrados hace más de 7 días
	 */
	record FotoGestion(long registradas, long enAtencion, long resueltas, long pendientesMenos24h,
			long pendientes1a3d, long pendientes3a7d, long pendientesMas7d) {
	}

	/**
	 * Cambios de estado de un rango.
	 *
	 * @param cerradas    incidencias distintas que pasaron a CERRADA en el rango
	 * @param reaperturas reaperturas hechas en el rango
	 */
	record EventosGestion(long cerradas, long reaperturas) {
	}

	/**
	 * Tiempos de un caso.
	 *
	 * @param fechaRegistro     cuándo se registró
	 * @param primeraAtencion   primer paso a EN_ATENCION; {@code null} si nunca se atendió
	 * @param primeraResolucion primer paso a RESUELTA; {@code null} si nunca se resolvió
	 * @param reaperturas       veces que se reabrió
	 */
	record TiemposCaso(OffsetDateTime fechaRegistro, OffsetDateTime primeraAtencion, OffsetDateTime primeraResolucion,
			long reaperturas) {
	}

}
