package com.segandina.sgi.model;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Vigilantes activos de una zona activa, contados en su zona efectiva (RF-07): quien cubre otra zona con una
 * cobertura temporal vigente cuenta en la cubierta y no en su base. Mapea la vista {@code v_despliegue_por_zona}, que es de solo
 * lectura: no tiene setters y Hibernate nunca escribe en ella ({@link Immutable}).
 */
@Entity
@Immutable
@Table(name = "v_despliegue_por_zona")
public class DespliegueZona {

	@Id
	@Column(name = "id_zona")
	private Integer idZona;

	@Column(name = "nombre_zona")
	private String nombreZona;

	@Column(name = "vigilantes_activos")
	private Long vigilantesActivos;

	/** Cuántos de los vigilantes activos están en la zona por una cobertura temporal. */
	@Column(name = "vigilantes_en_cobertura")
	private Long vigilantesEnCobertura;

	/** Constructor requerido por JPA. */
	protected DespliegueZona() {
	}

	/**
	 * Crea una fila con sus valores (para pruebas; en ejecución las filas las arma Hibernate desde la vista).
	 *
	 * @param idZona            id de la zona
	 * @param nombreZona        nombre de la zona
	 * @param vigilantesActivos     vigilantes activos en la zona (por base o por cobertura)
	 * @param vigilantesEnCobertura de ellos, los que están por una cobertura temporal
	 */
	public DespliegueZona(Integer idZona, String nombreZona, Long vigilantesActivos, Long vigilantesEnCobertura) {
		this.idZona = idZona;
		this.nombreZona = nombreZona;
		this.vigilantesActivos = vigilantesActivos;
		this.vigilantesEnCobertura = vigilantesEnCobertura;
	}

	public Integer getIdZona() {
		return idZona;
	}

	public String getNombreZona() {
		return nombreZona;
	}

	public Long getVigilantesActivos() {
		return vigilantesActivos;
	}

	public Long getVigilantesEnCobertura() {
		return vigilantesEnCobertura;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		return o instanceof DespliegueZona otra && idZona != null && idZona.equals(otra.getIdZona());
	}

	@Override
	public int hashCode() {
		return DespliegueZona.class.hashCode();
	}

}
