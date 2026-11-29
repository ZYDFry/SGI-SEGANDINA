package com.segandina.sgi.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * Estado de atención de una incidencia (RF-10). Refleja la tabla {@code estado_atencion}.
 * <p>
 * Flujo: {@code REGISTRADA → EN_ATENCION → RESUELTA → CERRADA}. Reabrir lleva un caso {@code RESUELTA} o
 * {@code CERRADA} de vuelta a {@code EN_ATENCION}. Estas transiciones son la primera capa de control; la segunda es
 * el CHECK {@code chk_inc_estado_transicion} de {@code incidencia_estado}, que debe permitir exactamente los mismos
 * pares.
 */
public enum EstadoAtencion {

	REGISTRADA("Registrada", 1, true),
	EN_ATENCION("En atención", 2, true),
	RESUELTA("Resuelta", 3, false),
	CERRADA("Cerrada", 4, false);

	private final String etiqueta;
	private final int orden;
	private final boolean pendiente;

	EstadoAtencion(String etiqueta, int orden, boolean pendiente) {
		this.etiqueta = etiqueta;
		this.orden = orden;
		this.pendiente = pendiente;
	}

	/** Código guardado en la BD (igual al nombre de la constante). */
	public String getCodigo() {
		return name();
	}

	/** Texto en español que se muestra al usuario (columna {@code nombre}). */
	public String getEtiqueta() {
		return etiqueta;
	}

	/** Posición del estado en el flujo, de 1 a 4. */
	public int getOrden() {
		return orden;
	}

	/** {@code true} si el caso en este estado cuenta como pendiente de atención. */
	public boolean isPendiente() {
		return pendiente;
	}

	/**
	 * Estados a los que se puede pasar desde este.
	 *
	 * @return conjunto nuevo (modificable por el llamador) con los destinos permitidos
	 */
	public Set<EstadoAtencion> getTransicionesPermitidas() {
		return switch (this) {
			case REGISTRADA -> EnumSet.of(EN_ATENCION);
			case EN_ATENCION -> EnumSet.of(RESUELTA);
			case RESUELTA -> EnumSet.of(CERRADA, EN_ATENCION);
			case CERRADA -> EnumSet.of(EN_ATENCION);
		};
	}

	/**
	 * Indica si la transición de este estado a {@code destino} está permitida.
	 *
	 * @param destino estado nuevo; {@code null} nunca está permitido
	 * @return {@code true} si la transición es válida
	 */
	public boolean puedePasarA(EstadoAtencion destino) {
		return destino != null && getTransicionesPermitidas().contains(destino);
	}

	/**
	 * Indica si pasar de este estado a {@code destino} es una reapertura: de {@code RESUELTA} o {@code CERRADA} a
	 * {@code EN_ATENCION}. Una reapertura exige un motivo.
	 *
	 * @param destino estado nuevo
	 * @return {@code true} si es una reapertura permitida
	 */
	public boolean esReapertura(EstadoAtencion destino) {
		return (this == RESUELTA || this == CERRADA) && destino == EN_ATENCION;
	}

}
