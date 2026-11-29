package com.segandina.sgi.dao;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.RangoFechas;
import com.segandina.sgi.model.Incidencia;

import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;

/**
 * DAO de la tabla {@code incidencia}. Las consultas agregadas del dashboard están en
 * {@link IncidenciaEstadisticasDao} y las de la gestión del caso (RF-10) en {@link GestionEstadisticasDao}.
 */
public interface IncidenciaDao extends JpaRepository<Incidencia, Long>, JpaSpecificationExecutor<Incidencia>,
		IncidenciaEstadisticasDao, GestionEstadisticasDao {

	/**
	 * Busca una incidencia y bloquea su fila hasta el fin de la transacción ({@code SELECT ... FOR UPDATE}), para que
	 * dos cambios de estado simultáneos sobre el mismo caso se apliquen uno detrás del otro (RF-10). Las relaciones se
	 * cargan al usarlas, dentro de la misma transacción.
	 *
	 * @param idIncidencia id de la incidencia
	 * @return la incidencia bloqueada, o vacío si no existe
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT i FROM Incidencia i WHERE i.idIncidencia = :idIncidencia")
	Optional<Incidencia> findParaGestion(@Param("idIncidencia") Long idIncidencia);

	/**
	 * Busca una incidencia con zona, tipo, nivel y usuario cargados en la misma consulta (detalle del caso, RF-10).
	 *
	 * @param idIncidencia id de la incidencia
	 * @return la incidencia, o vacío si no existe
	 */
	@EntityGraph(attributePaths = { "zona", "tipoEvento", "nivelGravedad", "usuario" })
	Optional<Incidencia> findConRelacionesByIdIncidencia(Long idIncidencia);

	/**
	 * Orden del historial y de los reportes: más reciente primero; el id desempata incidencias con la misma fecha
	 * para que la paginación sea estable.
	 */
	Sort ORDEN_HISTORIAL = Sort.by(Sort.Order.desc("fechaHora"), Sort.Order.desc("idIncidencia"));

	/**
	 * Busca incidencias paginadas cargando zona, tipo, nivel y usuario en la misma consulta (historial RF-04).
	 *
	 * @param spec     condición de búsqueda, normalmente {@link #conFiltros(RangoFechas, IncidenciaFiltro)}
	 * @param pageable página, tamaño y orden
	 * @return página de incidencias con sus relaciones cargadas
	 */
	@Override
	@EntityGraph(attributePaths = { "zona", "tipoEvento", "nivelGravedad", "usuario" })
	Page<Incidencia> findAll(Specification<Incidencia> spec, Pageable pageable);

	/**
	 * Busca todas las incidencias que cumplen la condición, sin paginar, cargando zona, tipo, nivel y usuario en
	 * la misma consulta (reportes RF-06).
	 *
	 * @param spec condición de búsqueda, normalmente {@link #conFiltros(RangoFechas, IncidenciaFiltro)}
	 * @param sort orden, normalmente {@link #ORDEN_HISTORIAL}
	 * @return las incidencias con sus relaciones cargadas
	 */
	@Override
	@EntityGraph(attributePaths = { "zona", "tipoEvento", "nivelGravedad", "usuario" })
	List<Incidencia> findAll(Specification<Incidencia> spec, Sort sort);

	/**
	 * Arma la condición de búsqueda de incidencias: {@code fecha_hora} dentro de
	 * {@code [rango.inicio(), rango.fin())} y, si tienen valor, zona, nivel de gravedad, tipo de evento y estado de
	 * atención actual (RF-10).
	 *
	 * @param rango  rango de días ya resuelto
	 * @param filtro filtros opcionales; su periodo y fechas no se usan aquí (ya están en {@code rango})
	 * @return la especificación para la consulta
	 */
	static Specification<Incidencia> conFiltros(RangoFechas rango, IncidenciaFiltro filtro) {
		return (root, query, cb) -> {
			List<Predicate> condiciones = new ArrayList<>();
			condiciones.add(cb.greaterThanOrEqualTo(root.get("fechaHora"), rango.inicio()));
			condiciones.add(cb.lessThan(root.get("fechaHora"), rango.fin()));
			if (filtro != null) {
				if (filtro.idZona() != null) {
					condiciones.add(cb.equal(root.get("zona").get("idZona"), filtro.idZona()));
				}
				if (filtro.idNivelGravedad() != null) {
					condiciones.add(cb.equal(root.get("nivelGravedad").get("idNivelGravedad"), filtro.idNivelGravedad()));
				}
				if (filtro.idTipoEvento() != null) {
					condiciones.add(cb.equal(root.get("tipoEvento").get("idTipoEvento"), filtro.idTipoEvento()));
				}
				if (filtro.estado() != null) {
					condiciones.add(cb.equal(root.get("estadoAtencion"), filtro.estado()));
				}
			}
			return cb.and(condiciones.toArray(Predicate[]::new));
		};
	}

	/**
	 * Condición "registrada por este usuario" ({@code incidencia.id_usuario}), para "Mis incidencias" (RF-04). Se
	 * combina con {@link #conFiltros(RangoFechas, IncidenciaFiltro)} mediante {@code and}.
	 *
	 * @param idUsuario id del usuario que registró las incidencias
	 * @return la especificación para la consulta
	 */
	static Specification<Incidencia> delUsuario(Long idUsuario) {
		return (root, query, cb) -> cb.equal(root.get("usuario").get("idUsuario"), idUsuario);
	}

}
