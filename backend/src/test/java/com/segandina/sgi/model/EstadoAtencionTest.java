package com.segandina.sgi.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Verifica que {@link EstadoAtencion} y {@link ResultadoResolucion} coinciden con la base de datos: los pares del CHECK
 * {@code chk_inc_estado_transicion}, la semilla de {@code estado_atencion} y los valores de
 * {@code chk_inc_estado_resultado_valor}, leídos de {@code docs/modelo_datos.sql} y de la migración 1.3.
 */
class EstadoAtencionTest {

	private static final Pattern CHECK_TRANSICION = Pattern.compile(
			"chk_inc_estado_transicion CHECK \\(estado_anterior IS NULL OR \\(estado_anterior, estado_nuevo\\) IN \\((.*?\\))\\)\\)",
			Pattern.DOTALL);
	private static final Pattern PAR = Pattern.compile("\\('([A-Z_]+)'\\s*,\\s*'([A-Z_]+)'\\)");
	private static final Pattern SEMILLA = Pattern.compile(
			"INSERT INTO estado_atencion \\(codigo, nombre, orden, pendiente\\) VALUES(.*?);", Pattern.DOTALL);
	private static final Pattern FILA_SEMILLA = Pattern.compile(
			"\\('([A-Z_]+)',\\s*'([^']+)',\\s*(\\d+),\\s*(TRUE|FALSE)\\)");
	private static final Pattern CHECK_RESULTADO = Pattern.compile("resultado IN \\(([^)]*)\\)");
	private static final Pattern VALOR = Pattern.compile("'([A-Z_]+)'");

	@ParameterizedTest
	@ValueSource(strings = { "modelo_datos.sql", "migraciones/v1.3_gestion_casos.sql" })
	void transicionesCoincidenConElCheck(String archivo) throws IOException {
		Matcher check = CHECK_TRANSICION.matcher(leer(archivo));
		assertTrue(check.find(), "no se encontró chk_inc_estado_transicion en " + archivo);
		Set<String> enSql = new TreeSet<>();
		Matcher par = PAR.matcher(check.group(1));
		while (par.find()) {
			enSql.add(par.group(1) + "->" + par.group(2));
		}

		Set<String> enJava = new TreeSet<>();
		for (EstadoAtencion origen : EstadoAtencion.values()) {
			for (EstadoAtencion destino : EstadoAtencion.values()) {
				if (origen.puedePasarA(destino)) {
					enJava.add(origen.name() + "->" + destino.name());
				}
			}
		}
		assertEquals(enJava, enSql);
	}

	@ParameterizedTest
	@ValueSource(strings = { "modelo_datos.sql", "migraciones/v1.3_gestion_casos.sql" })
	void semillaCoincideConElEnum(String archivo) throws IOException {
		Matcher semilla = SEMILLA.matcher(leer(archivo));
		assertTrue(semilla.find(), "no se encontró la semilla de estado_atencion en " + archivo);
		Set<String> enSql = new HashSet<>();
		Matcher fila = FILA_SEMILLA.matcher(semilla.group(1));
		while (fila.find()) {
			enSql.add(fila.group(1) + "|" + fila.group(2) + "|" + fila.group(3) + "|"
					+ Boolean.parseBoolean(fila.group(4).toLowerCase()));
		}
		Set<String> enJava = new HashSet<>();
		for (EstadoAtencion estado : EstadoAtencion.values()) {
			enJava.add(estado.getCodigo() + "|" + estado.getEtiqueta() + "|" + estado.getOrden() + "|"
					+ estado.isPendiente());
		}
		assertEquals(enJava, enSql);
	}

	@ParameterizedTest
	@ValueSource(strings = { "modelo_datos.sql", "migraciones/v1.3_gestion_casos.sql" })
	void resultadosCoincidenConElCheck(String archivo) throws IOException {
		Matcher check = CHECK_RESULTADO.matcher(leer(archivo));
		assertTrue(check.find(), "no se encontró chk_inc_estado_resultado_valor en " + archivo);
		Set<String> enSql = new TreeSet<>();
		Matcher valor = VALOR.matcher(check.group(1));
		while (valor.find()) {
			enSql.add(valor.group(1));
		}
		Set<String> enJava = new TreeSet<>(Arrays.stream(ResultadoResolucion.values()).map(Enum::name).toList());
		assertEquals(enJava, enSql);
	}

	@Test
	void reglasDelFlujo() {
		assertFalse(EstadoAtencion.REGISTRADA.puedePasarA(EstadoAtencion.RESUELTA));
		assertFalse(EstadoAtencion.REGISTRADA.puedePasarA(EstadoAtencion.CERRADA));
		assertFalse(EstadoAtencion.EN_ATENCION.puedePasarA(EstadoAtencion.REGISTRADA));
		assertFalse(EstadoAtencion.CERRADA.puedePasarA(EstadoAtencion.RESUELTA));
		assertFalse(EstadoAtencion.EN_ATENCION.puedePasarA(null));
		assertTrue(EstadoAtencion.CERRADA.esReapertura(EstadoAtencion.EN_ATENCION));
		assertTrue(EstadoAtencion.RESUELTA.esReapertura(EstadoAtencion.EN_ATENCION));
		assertFalse(EstadoAtencion.REGISTRADA.esReapertura(EstadoAtencion.EN_ATENCION));
		assertTrue(EstadoAtencion.EN_ATENCION.isPendiente());
		assertFalse(EstadoAtencion.CERRADA.isPendiente());
	}

	// Los tests corren desde backend/; los scripts viven en docs/ de la raíz del repositorio
	private static String leer(String archivo) throws IOException {
		return Files.readString(Path.of("..", "docs", archivo), StandardCharsets.UTF_8);
	}

}
