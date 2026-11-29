package com.segandina.sgi.model;

import java.time.OffsetDateTime;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.Generated;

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
 * Incidencia reportada en campo. Tabla {@code incidencia}.
 * <p>
 * {@code fechaHora} es cuándo ocurrió el hecho; {@code fechaRegistro} es cuándo se guardó
 * y la asigna la base de datos ({@code DEFAULT now()}), por eso no se inserta ni actualiza desde Java.
 * <p>
 * Desde Java solo se insertan {@code fecha_hora, descripcion, id_tipo_evento, id_nivel_gravedad, id_usuario,
 * id_zona} y se actualizan esas mismas sin {@code id_usuario}: son exactamente las columnas que el rol
 * {@code app_sgi} tiene permitidas en la BD (permisos por columna, versión 1.3).
 */
@Entity
@Table(name = "incidencia")
public class Incidencia {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id_incidencia")
	private Long idIncidencia;

	@Column(name = "fecha_hora", nullable = false)
	private OffsetDateTime fechaHora;

	@Column(name = "fecha_registro", nullable = false, insertable = false, updatable = false)
	private OffsetDateTime fechaRegistro;

	@Column(name = "descripcion", nullable = false, columnDefinition = "text")
	private String descripcion;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_tipo_evento", nullable = false)
	private TipoEvento tipoEvento;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_nivel_gravedad", nullable = false)
	private NivelGravedad nivelGravedad;

	/** Usuario que registró la incidencia (siempre el del token, nunca el del body). No cambia al corregirla. */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_usuario", nullable = false, updatable = false)
	private Usuario usuario;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "id_zona", nullable = false)
	private Zona zona;

	/**
	 * Estado de atención actual (RF-10). Es una copia del último cambio de {@code incidencia_estado} que mantiene un
	 * trigger de la BD: Java nunca la escribe y {@code app_sgi} no tiene permiso sobre esta columna. Se cambia
	 * insertando un {@link IncidenciaEstado}.
	 */
	@Enumerated(EnumType.STRING)
	@ColumnDefault("'REGISTRADA'")
	@Generated
	@Column(name = "estado_atencion", nullable = false, length = 20, insertable = false, updatable = false)
	private EstadoAtencion estadoAtencion;

	public Long getIdIncidencia() {
		return idIncidencia;
	}

	public void setIdIncidencia(Long idIncidencia) {
		this.idIncidencia = idIncidencia;
	}

	public OffsetDateTime getFechaHora() {
		return fechaHora;
	}

	public void setFechaHora(OffsetDateTime fechaHora) {
		this.fechaHora = fechaHora;
	}

	public OffsetDateTime getFechaRegistro() {
		return fechaRegistro;
	}

	public String getDescripcion() {
		return descripcion;
	}

	public void setDescripcion(String descripcion) {
		this.descripcion = descripcion;
	}

	public TipoEvento getTipoEvento() {
		return tipoEvento;
	}

	public void setTipoEvento(TipoEvento tipoEvento) {
		this.tipoEvento = tipoEvento;
	}

	public NivelGravedad getNivelGravedad() {
		return nivelGravedad;
	}

	public void setNivelGravedad(NivelGravedad nivelGravedad) {
		this.nivelGravedad = nivelGravedad;
	}

	public Usuario getUsuario() {
		return usuario;
	}

	public void setUsuario(Usuario usuario) {
		this.usuario = usuario;
	}

	public Zona getZona() {
		return zona;
	}

	public void setZona(Zona zona) {
		this.zona = zona;
	}

	public EstadoAtencion getEstadoAtencion() {
		return estadoAtencion;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		return o instanceof Incidencia otra && idIncidencia != null && idIncidencia.equals(otra.getIdIncidencia());
	}

	@Override
	public int hashCode() {
		return Incidencia.class.hashCode();
	}

}
