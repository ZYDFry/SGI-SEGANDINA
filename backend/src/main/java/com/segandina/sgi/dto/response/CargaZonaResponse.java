package com.segandina.sgi.dto.response;

/**
 * Carga de trabajo de una zona en un rango (RF-07): incidencias del rango frente a los vigilantes activos que están hoy
 * en ella (zona efectiva: por base o por cobertura temporal vigente). Sirve para decidir a qué zona conviene mover personal.
 *
 * @param idZona                  id de la zona
 * @param nombreZona              nombre de la zona
 * @param incidencias             incidencias de la zona en el rango, con los filtros de nivel y tipo
 * @param vigilantesActivos       vigilantes activos en la zona hoy, por base o cobertura (no depende del rango)
 * @param incidenciasPorVigilante incidencias / vigilantes, redondeado a 2 decimales; {@code null} si la zona no tiene
 *                                vigilantes
 * @param vigilantesEnCobertura   de los vigilantes activos, los que están por una cobertura temporal vigente
 */
public record CargaZonaResponse(Integer idZona, String nombreZona, long incidencias, long vigilantesActivos,
		Double incidenciasPorVigilante, long vigilantesEnCobertura) {

	/**
	 * Arma la fila calculando la relación incidencias por vigilante.
	 *
	 * @param idZona            id de la zona
	 * @param nombreZona        nombre de la zona
	 * @param incidencias       incidencias del rango
	 * @param vigilantesActivos     vigilantes activos en la zona (por base o cobertura)
	 * @param vigilantesEnCobertura de ellos, los que están por una cobertura temporal
	 * @return la carga de la zona
	 */
	public static CargaZonaResponse de(Integer idZona, String nombreZona, long incidencias, long vigilantesActivos,
			long vigilantesEnCobertura) {
		Double porVigilante = vigilantesActivos > 0
				? Math.round(incidencias * 100.0 / vigilantesActivos) / 100.0
				: null;
		return new CargaZonaResponse(idZona, nombreZona, incidencias, vigilantesActivos, porVigilante,
				vigilantesEnCobertura);
	}

}
