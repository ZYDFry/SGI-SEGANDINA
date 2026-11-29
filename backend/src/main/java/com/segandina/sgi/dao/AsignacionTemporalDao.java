package com.segandina.sgi.dao;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.segandina.sgi.model.AsignacionTemporal;

import jakarta.persistence.LockModeType;

/**
 * DAO de la tabla {@code asignacion_temporal} (coberturas, RF-07). Extiende {@link Repository} (no
 * {@code JpaRepository}, que trae métodos {@code delete}): una cobertura se cancela, nunca se borra.
 * <p>
 * "Vigente" en estas consultas: no cancelada, {@code desde <= ahora < hasta} y con la zona cubierta activa (si la
 * zona se desactiva, la cobertura deja de contar y el vigilante vuelve a su zona base).
 */
public interface AsignacionTemporalDao extends Repository<AsignacionTemporal, Long> {

	/**
	 * Inserta una cobertura nueva o guarda su cancelación.
	 *
	 * @param asignacion cobertura
	 * @return la cobertura guardada, con su id
	 */
	AsignacionTemporal save(AsignacionTemporal asignacion);

	/**
	 * Busca una cobertura por id bloqueando la fila, para que dos cancelaciones simultáneas no se crucen.
	 *
	 * @param id id de la cobertura
	 * @return la cobertura con su vigilante y su zona, o vacío si no existe
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT a FROM AsignacionTemporal a WHERE a.idAsignacionTemporal = :id")
	Optional<AsignacionTemporal> findParaCancelar(@Param("id") Long id);

	/**
	 * Coberturas vigentes de un vigilante en un instante (a lo sumo una: la BD impide solapamientos).
	 *
	 * @param idUsuario id del vigilante
	 * @param ahora     instante a evaluar
	 * @return la cobertura vigente con su zona cargada, o lista vacía si no cubre ninguna zona
	 */
	@EntityGraph(attributePaths = "zona")
	@Query("""
			SELECT a FROM AsignacionTemporal a
			WHERE a.usuario.idUsuario = :idUsuario
			  AND a.fechaCancelacion IS NULL
			  AND a.desde <= :ahora AND a.hasta > :ahora
			  AND a.zona.estadoActivo = TRUE""")
	List<AsignacionTemporal> findVigentes(@Param("idUsuario") Long idUsuario, @Param("ahora") OffsetDateTime ahora);

	/**
	 * Coberturas vigentes de varios vigilantes a la vez (listado del despliegue, sin una consulta por fila).
	 *
	 * @param idsUsuario ids de los vigilantes
	 * @param ahora      instante a evaluar
	 * @return las coberturas vigentes con su zona cargada
	 */
	@EntityGraph(attributePaths = "zona")
	@Query("""
			SELECT a FROM AsignacionTemporal a
			WHERE a.usuario.idUsuario IN :idsUsuario
			  AND a.fechaCancelacion IS NULL
			  AND a.desde <= :ahora AND a.hasta > :ahora
			  AND a.zona.estadoActivo = TRUE""")
	List<AsignacionTemporal> findVigentesDe(@Param("idsUsuario") Collection<Long> idsUsuario,
			@Param("ahora") OffsetDateTime ahora);

	/**
	 * Indica si el vigilante ya tiene una cobertura no cancelada que se cruza con {@code [desde, hasta)}.
	 *
	 * @param idUsuario id del vigilante
	 * @param desde     inicio de la nueva vigencia
	 * @param hasta     fin exclusivo de la nueva vigencia
	 * @return {@code true} si hay solapamiento
	 */
	@Query("""
			SELECT COUNT(a) > 0 FROM AsignacionTemporal a
			WHERE a.usuario.idUsuario = :idUsuario
			  AND a.fechaCancelacion IS NULL
			  AND a.desde < :hasta AND a.hasta > :desde""")
	boolean existsSolapada(@Param("idUsuario") Long idUsuario, @Param("desde") OffsetDateTime desde,
			@Param("hasta") OffsetDateTime hasta);

	/**
	 * Coberturas no canceladas que aún no terminan (vigentes y programadas), de todas las zonas, ordenadas por
	 * inicio.
	 *
	 * @param ahora instante a evaluar
	 * @return las coberturas con vigilante, su zona base, zona cubierta y autor cargados
	 */
	@EntityGraph(attributePaths = { "usuario", "usuario.zona", "zona", "usuarioRegistro" })
	@Query("""
			SELECT a FROM AsignacionTemporal a
			WHERE a.fechaCancelacion IS NULL AND a.hasta > :ahora
			ORDER BY a.desde, a.idAsignacionTemporal""")
	List<AsignacionTemporal> findVigentesYProgramadas(@Param("ahora") OffsetDateTime ahora);

	/**
	 * Coberturas vigentes y programadas de una zona cubierta, ordenadas por inicio.
	 *
	 * @param idZona id de la zona cubierta
	 * @param ahora  instante a evaluar
	 * @return las coberturas con vigilante, su zona base, zona cubierta y autor cargados
	 */
	@EntityGraph(attributePaths = { "usuario", "usuario.zona", "zona", "usuarioRegistro" })
	@Query("""
			SELECT a FROM AsignacionTemporal a
			WHERE a.fechaCancelacion IS NULL AND a.hasta > :ahora AND a.zona.idZona = :idZona
			ORDER BY a.desde, a.idAsignacionTemporal""")
	List<AsignacionTemporal> findVigentesYProgramadasDeZona(@Param("idZona") Integer idZona,
			@Param("ahora") OffsetDateTime ahora);

	/**
	 * Coberturas vigentes y programadas de un vigilante, ordenadas por inicio.
	 *
	 * @param idUsuario id del vigilante
	 * @param ahora     instante a evaluar
	 * @return las coberturas con vigilante, su zona base, zona cubierta y autor cargados
	 */
	@EntityGraph(attributePaths = { "usuario", "usuario.zona", "zona", "usuarioRegistro" })
	@Query("""
			SELECT a FROM AsignacionTemporal a
			WHERE a.fechaCancelacion IS NULL AND a.hasta > :ahora AND a.usuario.idUsuario = :idUsuario
			ORDER BY a.desde, a.idAsignacionTemporal""")
	List<AsignacionTemporal> findVigentesYProgramadasDeUsuario(@Param("idUsuario") Long idUsuario,
			@Param("ahora") OffsetDateTime ahora);

}
