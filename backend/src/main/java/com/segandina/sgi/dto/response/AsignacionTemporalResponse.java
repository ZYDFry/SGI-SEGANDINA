package com.segandina.sgi.dto.response;

import java.time.OffsetDateTime;

import com.segandina.sgi.model.AsignacionTemporal;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;

/**
 * Cobertura temporal para el Administrador y el Supervisor (RF-07). No incluye DNI ni contraseña.
 *
 * @param idAsignacion     id de la cobertura
 * @param idUsuario        id del Vigilante
 * @param nombreVigilante  nombres y apellidos del Vigilante
 * @param idZonaBase       zona base del Vigilante; {@code null} si no tiene
 * @param nombreZonaBase   nombre de la zona base; {@code null} si no tiene
 * @param idZona           zona cubierta
 * @param nombreZona       nombre de la zona cubierta
 * @param desde            inicio de la vigencia
 * @param hasta            fin exclusivo de la vigencia
 * @param motivo           motivo del reemplazo
 * @param estado           {@code VIGENTE}, {@code PROGRAMADA}, {@code VENCIDA} o {@code CANCELADA}
 * @param registradoPor    nombres y apellidos de quien la creó
 * @param fechaRegistro    cuándo se creó
 * @param fechaCancelacion cuándo se canceló; {@code null} si no se canceló
 */
public record AsignacionTemporalResponse(Long idAsignacion, Long idUsuario, String nombreVigilante, Integer idZonaBase,
		String nombreZonaBase, Integer idZona, String nombreZona, OffsetDateTime desde, OffsetDateTime hasta,
		String motivo, Estado estado, String registradoPor, OffsetDateTime fechaRegistro,
		OffsetDateTime fechaCancelacion) {

	/** Situación de la cobertura en el momento de la consulta. */
	public enum Estado {
		/** Todavía no empieza. */
		PROGRAMADA,
		/** En curso: el Vigilante está en la zona cubierta. */
		VIGENTE,
		/** Ya pasó {@code hasta}: el Vigilante volvió a su zona base. */
		VENCIDA,
		/** Se canceló antes de tiempo. */
		CANCELADA
	}

	/**
	 * Construye la respuesta desde la entidad. Debe llamarse dentro de una transacción (relaciones LAZY).
	 *
	 * @param asignacion cobertura
	 * @param ahora      instante con el que se calcula el estado
	 * @return la cobertura como DTO
	 */
	public static AsignacionTemporalResponse desde(AsignacionTemporal asignacion, OffsetDateTime ahora) {
		Usuario vigilante = asignacion.getUsuario();
		Zona base = vigilante.getZona();
		return new AsignacionTemporalResponse(
				asignacion.getIdAsignacionTemporal(),
				vigilante.getIdUsuario(),
				nombreCompleto(vigilante),
				base != null ? base.getIdZona() : null,
				base != null ? base.getNombreZona() : null,
				asignacion.getZona().getIdZona(),
				asignacion.getZona().getNombreZona(),
				asignacion.getDesde(),
				asignacion.getHasta(),
				asignacion.getMotivo(),
				estado(asignacion, ahora),
				nombreCompleto(asignacion.getUsuarioRegistro()),
				asignacion.getFechaRegistro(),
				asignacion.getFechaCancelacion());
	}

	private static Estado estado(AsignacionTemporal asignacion, OffsetDateTime ahora) {
		if (asignacion.getFechaCancelacion() != null) {
			return Estado.CANCELADA;
		}
		if (asignacion.estaProgramada(ahora)) {
			return Estado.PROGRAMADA;
		}
		return asignacion.estaVigente(ahora) ? Estado.VIGENTE : Estado.VENCIDA;
	}

	private static String nombreCompleto(Usuario usuario) {
		StringBuilder nombre = new StringBuilder(usuario.getNombres()).append(' ').append(usuario.getApellidoPaterno());
		if (usuario.getApellidoMaterno() != null && !usuario.getApellidoMaterno().isBlank()) {
			nombre.append(' ').append(usuario.getApellidoMaterno());
		}
		return nombre.toString();
	}

}
