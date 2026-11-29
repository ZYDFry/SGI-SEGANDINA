package com.segandina.sgi.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.Test;

import com.segandina.sgi.dao.AsignacionTemporalDao;
import com.segandina.sgi.dao.AuditoriaDao;
import com.segandina.sgi.dao.IncidenciaEstadoDao;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * Verifica el mapeo de entidades por reflexión, sin levantar Spring ni conectarse a la BD.
 */
class MapeoEntidadesTest {

	@Test
	void cadaEntidadApuntaASuTabla() {
		Map<Class<?>, String> esperadas = Map.of(
				Rol.class, "rol",
				Zona.class, "zona",
				TipoEvento.class, "tipo_evento",
				NivelGravedad.class, "nivel_gravedad",
				Usuario.class, "usuario",
				Incidencia.class, "incidencia",
				Auditoria.class, "auditoria",
				IncidenciaEstado.class, "incidencia_estado",
				DespliegueZona.class, "v_despliegue_por_zona",
				AsignacionTemporal.class, "asignacion_temporal");

		esperadas.forEach((clase, tabla) -> {
			assertNotNull(clase.getAnnotation(Entity.class), clase.getSimpleName() + " sin @Entity");
			Table anotacion = clase.getAnnotation(Table.class);
			assertNotNull(anotacion, clase.getSimpleName() + " sin @Table");
			assertEquals(tabla, anotacion.name());
		});
	}

	@Test
	void auditoriaEsInmutable() {
		assertNotNull(Auditoria.class.getAnnotation(Immutable.class));
		boolean tieneSetters = Arrays.stream(Auditoria.class.getMethods())
				.anyMatch(m -> m.getName().startsWith("set"));
		assertFalse(tieneSetters, "Auditoria no debe exponer setters");
	}

	@Test
	void despliegueEsDeSoloLectura() {
		assertNotNull(DespliegueZona.class.getAnnotation(Immutable.class));
		boolean tieneSetters = Arrays.stream(DespliegueZona.class.getMethods())
				.anyMatch(m -> m.getName().startsWith("set"));
		assertFalse(tieneSetters, "DespliegueZona no debe exponer setters");
	}

	@Test
	void auditoriaDaoNoPermiteBorrar() {
		boolean tieneBorrado = Arrays.stream(AuditoriaDao.class.getMethods())
				.map(Method::getName)
				.anyMatch(n -> n.startsWith("delete"));
		assertFalse(tieneBorrado, "AuditoriaDao no debe exponer métodos delete");
	}

	@Test
	void incidenciaNoPermiteAsignarFechaRegistro() {
		boolean tieneSetter = Arrays.stream(Incidencia.class.getMethods())
				.filter(m -> Modifier.isPublic(m.getModifiers()))
				.anyMatch(m -> m.getName().equals("setFechaRegistro"));
		assertFalse(tieneSetter, "fecha_registro la asigna la BD");
	}

	@Test
	void incidenciaNoCambiaFechaRegistroNiAutorAlActualizar() throws NoSuchFieldException {
		Column fechaRegistro = Incidencia.class.getDeclaredField("fechaRegistro").getAnnotation(Column.class);
		assertFalse(fechaRegistro.insertable(), "fecha_registro no se inserta desde Java");
		assertFalse(fechaRegistro.updatable(), "fecha_registro no se actualiza desde Java");
		JoinColumn autor = Incidencia.class.getDeclaredField("usuario").getAnnotation(JoinColumn.class);
		assertFalse(autor.updatable(), "el autor de la incidencia nunca cambia");
	}

	@Test
	void historialDeEstadosEsInmutable() {
		assertNotNull(IncidenciaEstado.class.getAnnotation(Immutable.class));
		boolean tieneSetters = Arrays.stream(IncidenciaEstado.class.getMethods())
				.anyMatch(m -> m.getName().startsWith("set"));
		assertFalse(tieneSetters, "IncidenciaEstado no debe exponer setters");
		for (Field campo : IncidenciaEstado.class.getDeclaredFields()) {
			Column columna = campo.getAnnotation(Column.class);
			JoinColumn union = campo.getAnnotation(JoinColumn.class);
			if (columna != null) {
				assertFalse(columna.updatable(), campo.getName() + " debe ser updatable = false");
			}
			if (union != null) {
				assertFalse(union.updatable(), campo.getName() + " debe ser updatable = false");
			}
		}
		Column fecha = campoColumna(IncidenciaEstado.class, "fechaHora");
		assertFalse(fecha.insertable(), "fecha_hora del historial la asigna la BD");
	}

	@Test
	void incidenciaEstadoDaoNoPermiteBorrar() {
		boolean tieneBorrado = Arrays.stream(IncidenciaEstadoDao.class.getMethods())
				.map(Method::getName)
				.anyMatch(n -> n.startsWith("delete"));
		assertFalse(tieneBorrado, "IncidenciaEstadoDao no debe exponer métodos delete");
	}

	@Test
	void asignacionTemporalDaoNoPermiteBorrar() {
		boolean tieneBorrado = Arrays.stream(AsignacionTemporalDao.class.getMethods())
				.map(Method::getName)
				.anyMatch(n -> n.startsWith("delete"));
		assertFalse(tieneBorrado, "AsignacionTemporalDao no debe exponer métodos delete: una cobertura se cancela");
	}

	@Test
	void asignacionTemporalSoloActualizaLaCancelacion() throws NoSuchFieldException {
		// Coincide con los permisos por columna de app_sgi: INSERT de los datos, UPDATE solo de la cancelación
		for (String campo : List.of("desde", "hasta", "motivo")) {
			assertFalse(campoColumna(AsignacionTemporal.class, campo).updatable(), campo + " no se actualiza");
		}
		for (String campo : List.of("usuario", "zona", "usuarioRegistro")) {
			JoinColumn columna = AsignacionTemporal.class.getDeclaredField(campo).getAnnotation(JoinColumn.class);
			assertFalse(columna.updatable(), campo + " no se actualiza");
		}
		assertFalse(campoColumna(AsignacionTemporal.class, "fechaRegistro").insertable(), "la pone la BD");
		assertFalse(campoColumna(AsignacionTemporal.class, "fechaCancelacion").insertable());
		assertTrue(campoColumna(AsignacionTemporal.class, "fechaCancelacion").updatable());
		JoinColumn cancelacion = AsignacionTemporal.class.getDeclaredField("usuarioCancelacion")
				.getAnnotation(JoinColumn.class);
		assertFalse(cancelacion.insertable());
		assertTrue(cancelacion.updatable());
	}

	@Test
	void estadoDeAtencionLoEscribeSoloLaBaseDeDatos() {
		Column estado = campoColumna(Incidencia.class, "estadoAtencion");
		assertFalse(estado.insertable(), "estado_atencion no se inserta desde Java");
		assertFalse(estado.updatable(), "estado_atencion no se actualiza desde Java");
		boolean tieneSetter = Arrays.stream(Incidencia.class.getMethods())
				.anyMatch(m -> m.getName().equals("setEstadoAtencion"));
		assertFalse(tieneSetter, "el estado se cambia insertando un IncidenciaEstado");
	}

	@Test
	void columnasDniSeMapeanComoChar8() throws NoSuchFieldException {
		for (Field campo : List.of(Usuario.class.getDeclaredField("dni"),
				Auditoria.class.getDeclaredField("dniIntentado"))) {
			JdbcTypeCode tipo = campo.getAnnotation(JdbcTypeCode.class);
			assertNotNull(tipo, campo.getName() + " sin @JdbcTypeCode");
			assertEquals(SqlTypes.CHAR, tipo.value(), campo.getName() + " debe mapearse como CHAR (bpchar)");
			assertEquals(8, campo.getAnnotation(Column.class).length());
		}
	}

	@Test
	void usuarioNuevoEstaActivoPorDefecto() {
		assertTrue(new Usuario().getEstadoActivo());
	}

	@Test
	void catalogoNuevoEstaActivoPorDefecto() {
		assertTrue(new Zona().getEstadoActivo());
		assertTrue(new TipoEvento().getEstadoActivo());
		assertTrue(new NivelGravedad().getEstadoActivo());
	}

	private static Column campoColumna(Class<?> clase, String campo) {
		try {
			return clase.getDeclaredField(campo).getAnnotation(Column.class);
		} catch (NoSuchFieldException e) {
			throw new AssertionError(clase.getSimpleName() + " sin el campo " + campo, e);
		}
	}

}
