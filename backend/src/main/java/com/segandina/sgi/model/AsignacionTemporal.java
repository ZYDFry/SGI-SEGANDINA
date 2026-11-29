package com.segandina.sgi.model;

import java.time.OffsetDateTime;

import org.hibernate.annotations.Generated;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Cobertura temporal de un Vigilante en otra zona (RF-02 y RF-07). Tabla {@code asignacion_temporal}.
 * <p>
 * La vigencia es {@code [desde, hasta)}: vence sola al llegar {@code hasta}. Nunca se borra: se cancela una sola
 * vez con {@link #cancelar(Usuario, OffsetDateTime)}. Por eso los datos de la cobertura son {@code updatable = false}
 * y los de la cancelación {@code insertable = false} (coinciden con los permisos por columna de {@code app_sgi}). En
 * la BD un trigger impide DELETE, TRUNCATE y cambiar algo que no sea la cancelación, y una restricción EXCLUDE impide
 * dos coberturas no canceladas del mismo vigilante que se crucen.
 */
@Entity
@Table(name = "asignacion_temporal")
public class AsignacionTemporal {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id_asignacion_temporal", updatable = false)
	private Long idAsignacionTemporal;

	/** Vigilante que cubre la zona. */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_usuario", nullable = false, updatable = false)
	private Usuario usuario;

	/** Zona cubierta. */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_zona", nullable = false, updatable = false)
	private Zona zona;

	@Column(name = "desde", nullable = false, updatable = false)
	private OffsetDateTime desde;

	/** Fin exclusivo: a esta hora ya no está vigente. */
	@Column(name = "hasta", nullable = false, updatable = false)
	private OffsetDateTime hasta;

	@Column(name = "motivo", nullable = false, length = 300, updatable = false)
	private String motivo;

	/** Quién la creó (siempre el del token). */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_usuario_registro", nullable = false, updatable = false)
	private Usuario usuarioRegistro;

	@Generated
	@Column(name = "fecha_registro", nullable = false, insertable = false, updatable = false)
	private OffsetDateTime fechaRegistro;

	@Column(name = "fecha_cancelacion", insertable = false)
	private OffsetDateTime fechaCancelacion;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "id_usuario_cancelacion", insertable = false)
	private Usuario usuarioCancelacion;

	/** Constructor requerido por JPA. */
	protected AsignacionTemporal() {
	}

	/**
	 * Crea una cobertura lista para insertarse (las reglas ya las validó el servicio).
	 *
	 * @param usuario         Vigilante que cubre
	 * @param zona            zona cubierta
	 * @param desde           inicio de la vigencia
	 * @param hasta           fin exclusivo de la vigencia
	 * @param motivo          motivo del reemplazo
	 * @param usuarioRegistro quién la crea
	 */
	public AsignacionTemporal(Usuario usuario, Zona zona, OffsetDateTime desde, OffsetDateTime hasta, String motivo,
			Usuario usuarioRegistro) {
		this.usuario = usuario;
		this.zona = zona;
		this.desde = desde;
		this.hasta = hasta;
		this.motivo = motivo;
		this.usuarioRegistro = usuarioRegistro;
	}

	/**
	 * Indica si la cobertura está vigente en un instante: no cancelada y {@code desde <= ahora < hasta}. No mira si
	 * la zona sigue activa (eso lo decide la zona efectiva).
	 *
	 * @param ahora instante a evaluar
	 * @return {@code true} si está vigente
	 */
	public boolean estaVigente(OffsetDateTime ahora) {
		return fechaCancelacion == null && !desde.isAfter(ahora) && hasta.isAfter(ahora);
	}

	/**
	 * Indica si la cobertura todavía no empieza: no cancelada y {@code desde > ahora}.
	 *
	 * @param ahora instante a evaluar
	 * @return {@code true} si está programada
	 */
	public boolean estaProgramada(OffsetDateTime ahora) {
		return fechaCancelacion == null && desde.isAfter(ahora);
	}

	/**
	 * Marca la cobertura como cancelada. Solo cambian la fecha y el autor de la cancelación.
	 *
	 * @param autor quién la cancela
	 * @param ahora momento de la cancelación
	 */
	public void cancelar(Usuario autor, OffsetDateTime ahora) {
		this.usuarioCancelacion = autor;
		this.fechaCancelacion = ahora;
	}

	public Long getIdAsignacionTemporal() {
		return idAsignacionTemporal;
	}

	public Usuario getUsuario() {
		return usuario;
	}

	public Zona getZona() {
		return zona;
	}

	public OffsetDateTime getDesde() {
		return desde;
	}

	public OffsetDateTime getHasta() {
		return hasta;
	}

	public String getMotivo() {
		return motivo;
	}

	public Usuario getUsuarioRegistro() {
		return usuarioRegistro;
	}

	public OffsetDateTime getFechaRegistro() {
		return fechaRegistro;
	}

	public OffsetDateTime getFechaCancelacion() {
		return fechaCancelacion;
	}

	public Usuario getUsuarioCancelacion() {
		return usuarioCancelacion;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		return o instanceof AsignacionTemporal otra && idAsignacionTemporal != null
				&& idAsignacionTemporal.equals(otra.getIdAsignacionTemporal());
	}

	@Override
	public int hashCode() {
		return AsignacionTemporal.class.hashCode();
	}

}
