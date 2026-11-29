package com.segandina.sgi.model;

/**
 * Resultado con el que se resuelve un caso (RF-10). Obligatorio solo al pasar a {@link EstadoAtencion#RESUELTA}; se
 * guarda en la fila de {@code incidencia_estado} de esa resolución, así que una reapertura no lo pierde.
 * <p>
 * Permite separar en el análisis las falsas alarmas y los duplicados sin excluirlos del volumen de incidencias.
 */
public enum ResultadoResolucion {

	ATENDIDA("Atendida"),
	FALSA_ALARMA("Falsa alarma"),
	DUPLICADA("Duplicada"),
	/** Derivada a otra entidad (PNP, serenazgo). */
	DERIVADA("Derivada");

	private final String etiqueta;

	ResultadoResolucion(String etiqueta) {
		this.etiqueta = etiqueta;
	}

	/** Texto legible en español del resultado. */
	public String getEtiqueta() {
		return etiqueta;
	}

}
