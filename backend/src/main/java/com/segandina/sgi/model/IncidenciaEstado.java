package com.segandina.sgi.model;

import java.time.OffsetDateTime;

import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Cambio de estado de una incidencia (RF-10). Tabla {@code incidencia_estado}, solo inserción.
 * <p>
 * Es inmutable: no tiene setters, todas sus columnas son {@code updatable = false} y Hibernate nunca emite UPDATE
 * ({@link Immutable}). En la BD, triggers bloquean UPDATE/DELETE/TRUNCATE, otro trigger verifica que
 * {@code estadoAnterior} sea el estado actual y copia {@code estadoNuevo} a {@code incidencia.estado_atencion}, y
 * el estado inicial ({@code REGISTRADA}) lo inserta la BD al registrar la incidencia. {@code fechaHora} la asigna la
 * BD ({@code DEFAULT now()}).
 */
@Entity
@Immutable
@Table(name = "incidencia_estado")
public class IncidenciaEstado {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id_incidencia_estado", updatable = false)
	private Long idIncidenciaEstado;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_incidencia", nullable = false, updatable = false)
	private Incidencia incidencia;

	/** Estado del que parte el cambio; {@code null} solo en el registro inicial. */
	@Enumerated(EnumType.STRING)
	@Column(name = "estado_anterior", length = 20, updatable = false)
	private EstadoAtencion estadoAnterior;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado_nuevo", nullable = false, length = 20, updatable = false)
	private EstadoAtencion estadoNuevo;

	/** Solo al pasar a {@code RESUELTA}. */
	@Enumerated(EnumType.STRING)
	@Column(name = "resultado", length = 20, updatable = false)
	private ResultadoResolucion resultado;

	/** Comentario de la transición; al reabrir, el motivo. */
	@Column(name = "comentario", columnDefinition = "text", updatable = false)
	private String comentario;

	@Generated
	@Column(name = "fecha_hora", nullable = false, insertable = false, updatable = false)
	private OffsetDateTime fechaHora;

	/** Usuario que hizo el cambio (siempre el del token). */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_usuario", nullable = false, updatable = false)
	private Usuario usuario;

	/** Constructor requerido por JPA. */
	protected IncidenciaEstado() {
	}

	/**
	 * Crea un cambio de estado listo para insertarse.
	 *
	 * @param incidencia     incidencia que cambia de estado
	 * @param estadoAnterior estado actual de la incidencia ({@code null} solo para el registro inicial)
	 * @param estadoNuevo    estado al que pasa
	 * @param resultado      resultado de la resolución; solo si {@code estadoNuevo} es {@code RESUELTA}
	 * @param comentario     comentario de la transición o motivo de la reapertura
	 * @param usuario        usuario que hace el cambio
	 */
	public IncidenciaEstado(Incidencia incidencia, EstadoAtencion estadoAnterior, EstadoAtencion estadoNuevo,
			ResultadoResolucion resultado, String comentario, Usuario usuario) {
		this.incidencia = incidencia;
		this.estadoAnterior = estadoAnterior;
		this.estadoNuevo = estadoNuevo;
		this.resultado = resultado;
		this.comentario = comentario;
		this.usuario = usuario;
	}

	public Long getIdIncidenciaEstado() {
		return idIncidenciaEstado;
	}

	public Incidencia getIncidencia() {
		return incidencia;
	}

	public EstadoAtencion getEstadoAnterior() {
		return estadoAnterior;
	}

	public EstadoAtencion getEstadoNuevo() {
		return estadoNuevo;
	}

	public ResultadoResolucion getResultado() {
		return resultado;
	}

	public String getComentario() {
		return comentario;
	}

	public OffsetDateTime getFechaHora() {
		return fechaHora;
	}

	public Usuario getUsuario() {
		return usuario;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		return o instanceof IncidenciaEstado otro && idIncidenciaEstado != null
				&& idIncidenciaEstado.equals(otro.getIdIncidenciaEstado());
	}

	@Override
	public int hashCode() {
		return IncidenciaEstado.class.hashCode();
	}

}
