package com.segandina.sgi.dto.response;

import com.segandina.sgi.model.DespliegueZona;

/**
 * Vigilantes activos de una zona, contados en su zona efectiva (RF-07).
 *
 * @param idZona                id de la zona
 * @param nombreZona            nombre de la zona
 * @param vigilantesActivos     vigilantes activos en la zona, por base o por cobertura temporal (0 si no tiene)
 * @param vigilantesEnCobertura de ellos, los que están por una cobertura temporal
 */
public record DespliegueZonaResponse(Integer idZona, String nombreZona, long vigilantesActivos,
		long vigilantesEnCobertura) {

	/**
	 * Convierte una fila de la vista.
	 *
	 * @param fila fila de {@code v_despliegue_por_zona}
	 * @return el despliegue como DTO
	 */
	public static DespliegueZonaResponse desde(DespliegueZona fila) {
		return new DespliegueZonaResponse(fila.getIdZona(), fila.getNombreZona(),
				fila.getVigilantesActivos() != null ? fila.getVigilantesActivos() : 0,
				fila.getVigilantesEnCobertura() != null ? fila.getVigilantesEnCobertura() : 0);
	}

}
