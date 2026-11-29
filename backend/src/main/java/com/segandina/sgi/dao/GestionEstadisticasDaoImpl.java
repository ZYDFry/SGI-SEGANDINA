package com.segandina.sgi.dao;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.RangoFechas;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

/**
 * Implementación de {@link GestionEstadisticasDao} con consultas nativas, escritas para que también corran en H2 (la
 * base de los tests). Spring Data la une a {@link IncidenciaDao} por el sufijo {@code Impl}.
 * <p>
 * Los estados se comparan con literales fijos y los filtros de zona, nivel y tipo viajan como parámetros
 * ({@link IncidenciaEstadisticasDaoImpl#filtrosCatalogo}).
 */
public class GestionEstadisticasDaoImpl implements GestionEstadisticasDao {

	private static final String PENDIENTE = "i.estado_atencion IN ('REGISTRADA', 'EN_ATENCION')";
	private static final String REAPERTURA =
			"e.estado_nuevo = 'EN_ATENCION' AND e.estado_anterior IN ('RESUELTA', 'CERRADA')";

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	public FotoGestion fotoActual(IncidenciaFiltro filtro, OffsetDateTime ahora) {
		Map<String, Object> parametros = new HashMap<>();
		String filtros = filtrosCatalogo(filtro, parametros);
		parametros.put("hace24h", ahora.minus(Duration.ofHours(24)));
		parametros.put("hace3d", ahora.minus(Duration.ofDays(3)));
		parametros.put("hace7d", ahora.minus(Duration.ofDays(7)));
		Query consulta = entityManager.createNativeQuery("SELECT"
				+ " SUM(CASE WHEN i.estado_atencion = 'REGISTRADA' THEN 1 ELSE 0 END),"
				+ " SUM(CASE WHEN i.estado_atencion = 'EN_ATENCION' THEN 1 ELSE 0 END),"
				+ " SUM(CASE WHEN i.estado_atencion = 'RESUELTA' THEN 1 ELSE 0 END),"
				+ " SUM(CASE WHEN " + PENDIENTE + " AND i.fecha_registro > :hace24h THEN 1 ELSE 0 END),"
				+ " SUM(CASE WHEN " + PENDIENTE + " AND i.fecha_registro <= :hace24h AND i.fecha_registro > :hace3d"
				+ " THEN 1 ELSE 0 END),"
				+ " SUM(CASE WHEN " + PENDIENTE + " AND i.fecha_registro <= :hace3d AND i.fecha_registro > :hace7d"
				+ " THEN 1 ELSE 0 END),"
				+ " SUM(CASE WHEN " + PENDIENTE + " AND i.fecha_registro <= :hace7d THEN 1 ELSE 0 END)"
				+ " FROM incidencia i WHERE 1 = 1" + filtros);
		parametros.forEach(consulta::setParameter);
		Object[] fila = (Object[]) consulta.getSingleResult();
		return new FotoGestion(numero(fila[0]), numero(fila[1]), numero(fila[2]), numero(fila[3]), numero(fila[4]),
				numero(fila[5]), numero(fila[6]));
	}

	@Override
	public EventosGestion eventosEnRango(RangoFechas rango, IncidenciaFiltro filtro) {
		Map<String, Object> parametros = new HashMap<>();
		String filtros = filtrosCatalogo(filtro, parametros);
		parametros.put("inicio", rango.inicio());
		parametros.put("fin", rango.fin());
		Query consulta = entityManager.createNativeQuery("SELECT"
				+ " COUNT(DISTINCT CASE WHEN e.estado_nuevo = 'CERRADA' THEN e.id_incidencia END),"
				+ " SUM(CASE WHEN " + REAPERTURA + " THEN 1 ELSE 0 END)"
				+ " FROM incidencia_estado e JOIN incidencia i ON i.id_incidencia = e.id_incidencia"
				+ " WHERE e.fecha_hora >= :inicio AND e.fecha_hora < :fin" + filtros);
		parametros.forEach(consulta::setParameter);
		Object[] fila = (Object[]) consulta.getSingleResult();
		return new EventosGestion(numero(fila[0]), numero(fila[1]));
	}

	@Override
	public List<TiemposCaso> tiemposDeCasos(RangoFechas rango, IncidenciaFiltro filtro) {
		Map<String, Object> parametros = new HashMap<>();
		String filtros = filtrosCatalogo(filtro, parametros);
		parametros.put("inicio", rango.inicio());
		parametros.put("fin", rango.fin());
		Query consulta = entityManager.createNativeQuery("SELECT i.fecha_registro,"
				+ " MIN(CASE WHEN e.estado_nuevo = 'EN_ATENCION' THEN e.fecha_hora END),"
				+ " MIN(CASE WHEN e.estado_nuevo = 'RESUELTA' THEN e.fecha_hora END),"
				+ " SUM(CASE WHEN " + REAPERTURA + " THEN 1 ELSE 0 END)"
				+ " FROM incidencia i LEFT JOIN incidencia_estado e ON e.id_incidencia = i.id_incidencia"
				+ " WHERE i.fecha_hora >= :inicio AND i.fecha_hora < :fin" + filtros
				+ " GROUP BY i.id_incidencia, i.fecha_registro");
		parametros.forEach(consulta::setParameter);
		@SuppressWarnings("unchecked")
		List<Object[]> filas = consulta.getResultList();
		return filas.stream()
				.map(f -> new TiemposCaso(fecha(f[0]), fecha(f[1]), fecha(f[2]), numero(f[3])))
				.toList();
	}

	private static String filtrosCatalogo(IncidenciaFiltro filtro, Map<String, Object> parametros) {
		return IncidenciaEstadisticasDaoImpl.filtrosCatalogo(filtro, parametros, "i.id_zona", "i.id_nivel_gravedad",
				"i.id_tipo_evento");
	}

	// SUM sobre ninguna fila devuelve NULL
	private static long numero(Object valor) {
		return valor == null ? 0 : ((Number) valor).longValue();
	}

	// El tipo Java de un TIMESTAMPTZ en una consulta nativa depende del driver y de la configuración
	private static OffsetDateTime fecha(Object valor) {
		return switch (valor) {
			case null -> null;
			case OffsetDateTime f -> f;
			case Instant f -> f.atOffset(ZoneOffset.UTC);
			case ZonedDateTime f -> f.toOffsetDateTime();
			case Timestamp f -> f.toInstant().atOffset(ZoneOffset.UTC);
			default -> throw new IllegalStateException("Tipo de fecha no esperado: " + valor.getClass());
		};
	}

}
