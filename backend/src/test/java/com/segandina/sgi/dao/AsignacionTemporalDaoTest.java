package com.segandina.sgi.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import com.segandina.sgi.model.AsignacionTemporal;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;

import jakarta.persistence.EntityManager;

/**
 * Pruebas de las consultas de coberturas temporales (RF-07, CP-150 a CP-152) contra H2 en memoria (modo PostgreSQL):
 * vigencia antes, durante y después; exclusión de canceladas y de zonas inactivas; solapamiento; vigentes y
 * programadas por zona y por vigilante; y que la cancelación solo escribe sus columnas. La restricción EXCLUDE y el
 * trigger de PostgreSQL no existen en H2: los cubre el servicio y la migración. Cada test se revierte al final.
 */
@DataJpaTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:asignacion_temporal;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.hibernate.ddl-auto=create-drop" })
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AsignacionTemporalDaoTest {

	private static final OffsetDateTime AHORA = OffsetDateTime.of(2026, 11, 29, 15, 0, 0, 0, ZoneOffset.UTC);
	private static final String MOTIVO = "Reemplazo por descanso médico";

	@Autowired
	private AsignacionTemporalDao asignacionTemporalDao;

	@Autowired
	private EntityManager entityManager;

	private Usuario supervisor;
	private Usuario luis;
	private Usuario ana;
	private Zona base;
	private Zona cubierta;

	@BeforeEach
	void preparar() {
		// El DEFAULT de fecha_registro está en modelo_datos.sql; el esquema de Hibernate no lo trae
		entityManager.createNativeQuery(
				"ALTER TABLE asignacion_temporal ALTER COLUMN fecha_registro SET DEFAULT CURRENT_TIMESTAMP")
				.executeUpdate();

		Rol rolVigilante = new Rol();
		rolVigilante.setNombreRol("Vigilante");
		entityManager.persist(rolVigilante);
		Rol rolSupervisor = new Rol();
		rolSupervisor.setNombreRol("Supervisor");
		entityManager.persist(rolSupervisor);

		base = zona("Sede Miraflores");
		cubierta = zona("Almacén Callao");
		supervisor = usuario("44444444", "Ana", rolSupervisor, null);
		luis = usuario("33333333", "Luis", rolVigilante, base);
		ana = usuario("22222222", "Ana", rolVigilante, base);
	}

	@Test
	void vigenciaAntesDuranteYDespues() {
		guardar(luis, cubierta, AHORA, AHORA.plusHours(8));

		assertTrue(asignacionTemporalDao.findVigentes(luis.getIdUsuario(), AHORA.minusSeconds(1)).isEmpty(), "antes");
		assertEquals(1, asignacionTemporalDao.findVigentes(luis.getIdUsuario(), AHORA).size(), "al empezar");
		assertEquals(1, asignacionTemporalDao.findVigentes(luis.getIdUsuario(), AHORA.plusHours(4)).size(), "durante");
		// "hasta" es exclusivo: vence sola, sin ningún proceso
		assertTrue(asignacionTemporalDao.findVigentes(luis.getIdUsuario(), AHORA.plusHours(8)).isEmpty(), "después");
	}

	@Test
	void unaCoberturaCanceladaYaNoEstaVigente() {
		AsignacionTemporal cobertura = guardar(luis, cubierta, AHORA.minusHours(1), AHORA.plusHours(8));
		cobertura.cancelar(supervisor, AHORA);
		asignacionTemporalDao.save(cobertura);
		entityManager.flush();
		entityManager.clear();

		assertTrue(asignacionTemporalDao.findVigentes(luis.getIdUsuario(), AHORA.plusHours(1)).isEmpty());
		assertTrue(asignacionTemporalDao.findVigentesYProgramadasDeUsuario(luis.getIdUsuario(), AHORA).isEmpty());
		// La fila sigue ahí, con los datos de la cancelación
		AsignacionTemporal leida = entityManager.find(AsignacionTemporal.class, cobertura.getIdAsignacionTemporal());
		assertNotNull(leida.getFechaCancelacion());
		assertEquals(supervisor.getIdUsuario(), leida.getUsuarioCancelacion().getIdUsuario());
		assertEquals(MOTIVO, leida.getMotivo());
	}

	@Test
	void conLaZonaCubiertaInactivaLaCoberturaNoCuenta() {
		guardar(luis, cubierta, AHORA.minusHours(1), AHORA.plusHours(8));
		cubierta.setEstadoActivo(false);
		entityManager.flush();

		assertTrue(asignacionTemporalDao.findVigentes(luis.getIdUsuario(), AHORA).isEmpty());
		assertTrue(asignacionTemporalDao.findVigentesDe(List.of(luis.getIdUsuario()), AHORA).isEmpty());
	}

	@Test
	void detectaSolapamientosConVigenciaSemiabierta() {
		guardar(luis, cubierta, AHORA.plusDays(1), AHORA.plusDays(3));
		Long id = luis.getIdUsuario();

		assertTrue(asignacionTemporalDao.existsSolapada(id, AHORA.plusDays(2), AHORA.plusDays(4)), "se cruza");
		assertTrue(asignacionTemporalDao.existsSolapada(id, AHORA, AHORA.plusDays(5)), "la contiene");
		// Contiguas no se cruzan: una termina justo cuando empieza la otra
		assertFalse(asignacionTemporalDao.existsSolapada(id, AHORA, AHORA.plusDays(1)), "termina al empezar");
		assertFalse(asignacionTemporalDao.existsSolapada(id, AHORA.plusDays(3), AHORA.plusDays(4)), "empieza al terminar");
		// Otro vigilante no choca
		assertFalse(asignacionTemporalDao.existsSolapada(ana.getIdUsuario(), AHORA.plusDays(2), AHORA.plusDays(4)));
	}

	@Test
	void unaCanceladaNoImpideOtraEnLasMismasFechas() {
		AsignacionTemporal cobertura = guardar(luis, cubierta, AHORA.plusDays(1), AHORA.plusDays(3));
		cobertura.cancelar(supervisor, AHORA);
		asignacionTemporalDao.save(cobertura);
		entityManager.flush();

		assertFalse(asignacionTemporalDao.existsSolapada(luis.getIdUsuario(), AHORA.plusDays(1), AHORA.plusDays(3)));
	}

	@Test
	void listaVigentesYProgramadasPorZonaYPorVigilanteSinLasVencidas() {
		guardar(luis, cubierta, AHORA.minusDays(3), AHORA.minusDays(1));                 // vencida
		AsignacionTemporal vigente = guardar(luis, cubierta, AHORA.minusHours(1), AHORA.plusHours(5));
		AsignacionTemporal programada = guardar(ana, cubierta, AHORA.plusDays(1), AHORA.plusDays(2));
		AsignacionTemporal enLaBase = guardar(ana, base, AHORA.plusDays(5), AHORA.plusDays(6));
		entityManager.flush();
		entityManager.clear();

		List<Long> deLaZona = ids(asignacionTemporalDao.findVigentesYProgramadasDeZona(cubierta.getIdZona(), AHORA));
		assertEquals(List.of(vigente.getIdAsignacionTemporal(), programada.getIdAsignacionTemporal()), deLaZona);

		List<Long> deAna = ids(asignacionTemporalDao.findVigentesYProgramadasDeUsuario(ana.getIdUsuario(), AHORA));
		assertEquals(List.of(programada.getIdAsignacionTemporal(), enLaBase.getIdAsignacionTemporal()), deAna);

		assertEquals(3, asignacionTemporalDao.findVigentesYProgramadas(AHORA).size());
	}

	@Test
	void coberturasVigentesDeVariosVigilantes() {
		guardar(luis, cubierta, AHORA.minusHours(1), AHORA.plusHours(5));
		guardar(ana, cubierta, AHORA.plusDays(1), AHORA.plusDays(2));                    // programada

		List<AsignacionTemporal> vigentes = asignacionTemporalDao
				.findVigentesDe(List.of(luis.getIdUsuario(), ana.getIdUsuario()), AHORA);

		assertEquals(1, vigentes.size());
		assertEquals(luis.getIdUsuario(), vigentes.get(0).getUsuario().getIdUsuario());
		assertEquals("Almacén Callao", vigentes.get(0).getZona().getNombreZona());
	}

	@Test
	void laBaseDeDatosPoneLaFechaDeRegistro() {
		AsignacionTemporal cobertura = guardar(luis, cubierta, AHORA.plusDays(1), AHORA.plusDays(2));
		entityManager.flush();
		entityManager.clear();

		assertNotNull(entityManager.find(AsignacionTemporal.class, cobertura.getIdAsignacionTemporal()).getFechaRegistro());
	}

	private AsignacionTemporal guardar(Usuario vigilante, Zona zona, OffsetDateTime desde, OffsetDateTime hasta) {
		AsignacionTemporal guardada = asignacionTemporalDao
				.save(new AsignacionTemporal(vigilante, zona, desde, hasta, MOTIVO, supervisor));
		entityManager.flush();
		return guardada;
	}

	private static List<Long> ids(List<AsignacionTemporal> asignaciones) {
		return asignaciones.stream().map(AsignacionTemporal::getIdAsignacionTemporal).toList();
	}

	private Zona zona(String nombre) {
		Zona zona = new Zona();
		zona.setNombreZona(nombre);
		zona.setDepartamento("Lima");
		zona.setProvincia("Lima");
		zona.setDistrito("Lima");
		entityManager.persist(zona);
		return zona;
	}

	private Usuario usuario(String dni, String nombres, Rol rol, Zona zona) {
		Usuario usuario = new Usuario();
		usuario.setDni(dni);
		usuario.setNombres(nombres);
		usuario.setApellidoPaterno("Rojas");
		usuario.setContrasena("hash");
		usuario.setRol(rol);
		usuario.setZona(zona);
		entityManager.persist(usuario);
		return usuario;
	}

}
