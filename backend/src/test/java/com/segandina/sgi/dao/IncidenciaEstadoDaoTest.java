package com.segandina.sgi.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;

import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.Incidencia;
import com.segandina.sgi.model.IncidenciaEstado;
import com.segandina.sgi.model.NivelGravedad;
import com.segandina.sgi.model.ResultadoResolucion;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.TipoEvento;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;

import jakarta.persistence.EntityManager;

/**
 * Pruebas del historial de estados (RF-10) contra H2 en memoria (modo PostgreSQL): estado inicial de la incidencia,
 * fecha asignada por la BD, orden de las búsquedas y CHECK de la tabla. Cada test se revierte al final.
 */
@DataJpaTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:incidencia_estado;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.hibernate.ddl-auto=create-drop" })
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class IncidenciaEstadoDaoTest {

	private static final String COMENTARIO = "Comentario de prueba suficiente";

	@Autowired
	private IncidenciaEstadoDao incidenciaEstadoDao;

	@Autowired
	private EntityManager entityManager;

	private Usuario supervisor;
	private Incidencia incidencia;
	private Incidencia otra;

	@BeforeEach
	void preparar() {
		TablaIncidenciaEstadoH2.recrear(entityManager);

		Rol rol = new Rol();
		rol.setNombreRol("Supervisor");
		entityManager.persist(rol);
		supervisor = new Usuario();
		supervisor.setDni("44444444");
		supervisor.setNombres("Ana");
		supervisor.setApellidoPaterno("Quispe");
		supervisor.setContrasena("hash");
		supervisor.setRol(rol);
		entityManager.persist(supervisor);

		Zona zona = new Zona();
		zona.setNombreZona("Sede Miraflores");
		zona.setDepartamento("Lima");
		zona.setProvincia("Lima");
		zona.setDistrito("Miraflores");
		entityManager.persist(zona);
		TipoEvento tipo = new TipoEvento();
		tipo.setNombreTipoEvento("Robo");
		entityManager.persist(tipo);
		NivelGravedad nivel = new NivelGravedad();
		nivel.setNombreNivel("Alta");
		nivel.setOrden((short) 3);
		entityManager.persist(nivel);

		incidencia = incidencia(zona, tipo, nivel);
		otra = incidencia(zona, tipo, nivel);
		// En PostgreSQL el estado inicial lo inserta un trigger; en H2 se inserta a mano
		incidenciaEstadoDao.save(new IncidenciaEstado(incidencia, null, EstadoAtencion.REGISTRADA, null, null, supervisor));
		incidenciaEstadoDao.save(new IncidenciaEstado(otra, null, EstadoAtencion.REGISTRADA, null, null, supervisor));
	}

	@Test
	void incidenciaNuevaQuedaRegistradaPorDefecto() {
		assertEquals(EstadoAtencion.REGISTRADA, incidencia.getEstadoAtencion());
		entityManager.clear();
		assertEquals(EstadoAtencion.REGISTRADA,
				entityManager.find(Incidencia.class, incidencia.getIdIncidencia()).getEstadoAtencion());
	}

	@Test
	void saveTomaLaFechaDeLaBaseDeDatos() {
		IncidenciaEstado cambio = incidenciaEstadoDao.save(new IncidenciaEstado(incidencia, EstadoAtencion.REGISTRADA,
				EstadoAtencion.EN_ATENCION, null, COMENTARIO, supervisor));

		assertNotNull(cambio.getIdIncidenciaEstado());
		assertNotNull(cambio.getFechaHora());
		assertTrue(!cambio.getFechaHora().isAfter(OffsetDateTime.now().plusSeconds(5)));
	}

	@Test
	void historialEnOrdenYUltimoEstadoSoloDeLaIncidencia() {
		incidenciaEstadoDao.save(new IncidenciaEstado(incidencia, EstadoAtencion.REGISTRADA,
				EstadoAtencion.EN_ATENCION, null, COMENTARIO, supervisor));
		incidenciaEstadoDao.save(new IncidenciaEstado(incidencia, EstadoAtencion.EN_ATENCION,
				EstadoAtencion.RESUELTA, ResultadoResolucion.ATENDIDA, COMENTARIO, supervisor));
		entityManager.flush();
		entityManager.clear();

		List<IncidenciaEstado> historial = incidenciaEstadoDao
				.findByIncidenciaIdIncidenciaOrderByFechaHoraAscIdIncidenciaEstadoAsc(incidencia.getIdIncidencia());
		entityManager.clear();

		assertEquals(List.of(EstadoAtencion.REGISTRADA, EstadoAtencion.EN_ATENCION, EstadoAtencion.RESUELTA),
				historial.stream().map(IncidenciaEstado::getEstadoNuevo).toList());
		// El usuario viene en la misma consulta
		assertEquals("44444444", historial.get(2).getUsuario().getDni());
		assertEquals(ResultadoResolucion.ATENDIDA, historial.get(2).getResultado());

		IncidenciaEstado ultimo = incidenciaEstadoDao
				.findFirstByIncidenciaIdIncidenciaOrderByFechaHoraDescIdIncidenciaEstadoDesc(incidencia.getIdIncidencia())
				.orElseThrow();
		assertEquals(EstadoAtencion.RESUELTA, ultimo.getEstadoNuevo());
		assertEquals(EstadoAtencion.REGISTRADA, incidenciaEstadoDao
				.findFirstByIncidenciaIdIncidenciaOrderByFechaHoraDescIdIncidenciaEstadoDesc(otra.getIdIncidencia())
				.orElseThrow().getEstadoNuevo());
		assertEquals(4, incidenciaEstadoDao.count());
	}

	@Test
	void rechazaTransicionNoPermitida() {
		assertThrows(DataIntegrityViolationException.class, () -> incidenciaEstadoDao.save(new IncidenciaEstado(
				incidencia, EstadoAtencion.REGISTRADA, EstadoAtencion.CERRADA, null, COMENTARIO, supervisor)));
	}

	@Test
	void rechazaResolverSinResultado() {
		assertThrows(DataIntegrityViolationException.class, () -> incidenciaEstadoDao.save(new IncidenciaEstado(
				incidencia, EstadoAtencion.EN_ATENCION, EstadoAtencion.RESUELTA, null, COMENTARIO, supervisor)));
	}

	@Test
	void rechazaReaperturaSinMotivo() {
		assertThrows(DataIntegrityViolationException.class, () -> incidenciaEstadoDao.save(new IncidenciaEstado(
				incidencia, EstadoAtencion.CERRADA, EstadoAtencion.EN_ATENCION, null, "   corto  ", supervisor)));
	}

	private Incidencia incidencia(Zona zona, TipoEvento tipo, NivelGravedad nivel) {
		Incidencia nueva = new Incidencia();
		nueva.setFechaHora(OffsetDateTime.parse("2026-11-29T10:00:00-05:00"));
		nueva.setDescripcion("Prueba");
		nueva.setZona(zona);
		nueva.setTipoEvento(tipo);
		nueva.setNivelGravedad(nivel);
		nueva.setUsuario(supervisor);
		entityManager.persist(nueva);
		return nueva;
	}

}
