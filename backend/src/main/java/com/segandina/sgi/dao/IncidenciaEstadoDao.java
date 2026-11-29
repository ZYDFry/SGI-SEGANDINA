package com.segandina.sgi.dao;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.segandina.sgi.model.IncidenciaEstado;

/**
 * DAO de la tabla {@code incidencia_estado} (historial de estados del caso, RF-10), que es solo inserción.
 * <p>
 * Extiende {@link Repository} (no {@code JpaRepository}, que trae métodos {@code delete}) para exponer únicamente
 * inserción y consultas: no existen métodos de borrado ni de actualización. El orden es por {@code fechaHora} y el
 * id desempata cambios con la misma fecha.
 */
public interface IncidenciaEstadoDao extends Repository<IncidenciaEstado, Long> {

	/**
	 * Inserta un cambio de estado. En la BD, un trigger verifica que el estado anterior sea el actual y copia el
	 * estado nuevo a {@code incidencia.estado_atencion}.
	 *
	 * @param cambio cambio nuevo (sin id)
	 * @return el cambio guardado, con su id y su fecha asignados por la BD
	 */
	IncidenciaEstado save(IncidenciaEstado cambio);

	/**
	 * Historial de estados de una incidencia, del más antiguo al más reciente, con el usuario de cada cambio
	 * cargado en la misma consulta.
	 *
	 * @param idIncidencia id de la incidencia
	 * @return cambios en orden cronológico; vacío si la incidencia no tiene historial
	 */
	@EntityGraph(attributePaths = "usuario")
	List<IncidenciaEstado> findByIncidenciaIdIncidenciaOrderByFechaHoraAscIdIncidenciaEstadoAsc(Long idIncidencia);

	/**
	 * Último cambio de estado de una incidencia (el que define su estado actual).
	 *
	 * @param idIncidencia id de la incidencia
	 * @return el cambio más reciente, o vacío si no tiene historial
	 */
	Optional<IncidenciaEstado> findFirstByIncidenciaIdIncidenciaOrderByFechaHoraDescIdIncidenciaEstadoDesc(
			Long idIncidencia);

	/**
	 * Resoluciones (cambios a {@code RESUELTA}) de un conjunto de incidencias, de la más antigua a la más reciente,
	 * para las columnas "Fecha de resolución" y "Resultado" del reporte (RF-06).
	 *
	 * @param ids ids de las incidencias (conviene enviar bloques de hasta 1000)
	 * @return filas {@code [idIncidencia, fechaHora, resultado]} en orden cronológico
	 */
	@Query("SELECT e.incidencia.idIncidencia, e.fechaHora, e.resultado FROM IncidenciaEstado e"
			+ " WHERE e.estadoNuevo = com.segandina.sgi.model.EstadoAtencion.RESUELTA"
			+ " AND e.incidencia.idIncidencia IN :ids ORDER BY e.fechaHora, e.idIncidenciaEstado")
	List<Object[]> buscarResoluciones(@Param("ids") List<Long> ids);

	/**
	 * Cuenta todos los cambios de estado.
	 *
	 * @return total de filas del historial
	 */
	long count();

}
