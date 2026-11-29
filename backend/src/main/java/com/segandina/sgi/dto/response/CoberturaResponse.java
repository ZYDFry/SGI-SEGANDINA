package com.segandina.sgi.dto.response;

import java.time.OffsetDateTime;

import com.segandina.sgi.model.AsignacionTemporal;

/**
 * Cobertura temporal vigente de un Vigilante (RF-07): la zona que cubre ahora y hasta cuándo. Se usa en
 * {@code GET /api/auth/yo} (formulario de registro) y en el listado de vigilantes del despliegue.
 *
 * @param idAsignacion id de la cobertura
 * @param idZona       zona cubierta
 * @param nombreZona   nombre de la zona cubierta
 * @param hasta        fin de la vigencia (exclusivo)
 */
public record CoberturaResponse(Long idAsignacion, Integer idZona, String nombreZona, OffsetDateTime hasta) {

	/**
	 * Construye la respuesta desde la entidad, con su zona cargada.
	 *
	 * @param asignacion cobertura vigente
	 * @return la cobertura como DTO
	 */
	public static CoberturaResponse desde(AsignacionTemporal asignacion) {
		return new CoberturaResponse(asignacion.getIdAsignacionTemporal(), asignacion.getZona().getIdZona(),
				asignacion.getZona().getNombreZona(), asignacion.getHasta());
	}

}
