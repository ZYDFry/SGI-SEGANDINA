package com.segandina.sgi.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import com.segandina.sgi.dao.GestionEstadisticasDao.EventosGestion;
import com.segandina.sgi.dao.GestionEstadisticasDao.FotoGestion;
import com.segandina.sgi.dao.GestionEstadisticasDao.TiemposCaso;
import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.RangoFechas;
import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.Incidencia;
import com.segandina.sgi.model.NivelGravedad;
import com.segandina.sgi.model.ResultadoResolucion;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.TipoEvento;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;

import jakarta.persistence.EntityManager;

/**
 * Pruebas de las consultas de la gestión del caso (RF-10) y del filtro {@code estado} contra H2 en memoria (modo
 * PostgreSQL). Como en H2 no existen los triggers, las fechas del historial y la copia del estado actual en
 * {@code incidencia} se escriben a mano con SQL. Cada test se revierte al final.
 * <p>
 * Datos (hora de Lima, "ahora" = 29/11/2026 12:00, rango 20/11 al 29/11):
 * <ul>
 * <li>i1, zona A, 25/11 08:00: atendida a la 1 h, resuelta a las 10 h, cerrada el 26/11. Estado CERRADA.</li>
 * <li>i2, zona A, 26/11 08:00: atendida a las 2 h, resuelta a las 30 h, reabierta el 28/11. Estado EN_ATENCION.</li>
 * <li>i3, zona A, 29/11 06:00: sin atender. Estado REGISTRADA.</li>
 * <li>i4, zona A, 01/11 (fuera del rango): sin atender. Estado REGISTRADA.</li>
 * <li>i5, zona B, 27/11 10:00: atendida a la 1 h. Estado EN_ATENCION.</li>
 * </ul>
 */
@DataJpaTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:gestion_estadisticas;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.hibernate.ddl-auto=create-drop" })
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class GestionEstadisticasDaoTest {

	private static final OffsetDateTime AHORA = lima("2026-11-29T12:00");
	private static final RangoFechas RANGO = new RangoFechas(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 29));
	private static final String COMENTARIO = "Comentario de prueba suficiente";

	@Autowired
	private IncidenciaDao incidenciaDao;

	@Autowired
	private IncidenciaEstadoDao incidenciaEstadoDao;

	@Autowired
	private EntityManager entityManager;

	private Usuario supervisor;
	private Zona zonaA;
	private Zona zonaB;
	private TipoEvento tipo;
	private NivelGravedad nivel;
	private Incidencia i1;
	private Incidencia i2;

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
		zonaA = zona("Sede Miraflores");
		zonaB = zona("Sede Surco");
		tipo = new TipoEvento();
		tipo.setNombreTipoEvento("Alerta");
		entityManager.persist(tipo);
		nivel = new NivelGravedad();
		nivel.setNombreNivel("Media");
		nivel.setOrden((short) 2);
		entityManager.persist(nivel);

		i1 = incidencia(zonaA, "2026-11-25T08:00", EstadoAtencion.CERRADA);
		cambio(i1, EstadoAtencion.REGISTRADA, EstadoAtencion.EN_ATENCION, null, "2026-11-25T09:00");
		cambio(i1, EstadoAtencion.EN_ATENCION, EstadoAtencion.RESUELTA, ResultadoResolucion.ATENDIDA,
				"2026-11-25T18:00");
		cambio(i1, EstadoAtencion.RESUELTA, EstadoAtencion.CERRADA, null, "2026-11-26T08:00");

		i2 = incidencia(zonaA, "2026-11-26T08:00", EstadoAtencion.EN_ATENCION);
		cambio(i2, EstadoAtencion.REGISTRADA, EstadoAtencion.EN_ATENCION, null, "2026-11-26T10:00");
		cambio(i2, EstadoAtencion.EN_ATENCION, EstadoAtencion.RESUELTA, ResultadoResolucion.FALSA_ALARMA,
				"2026-11-27T14:00");
		cambio(i2, EstadoAtencion.RESUELTA, EstadoAtencion.EN_ATENCION, null, "2026-11-28T09:00");

		incidencia(zonaA, "2026-11-29T06:00", EstadoAtencion.REGISTRADA);
		incidencia(zonaA, "2026-11-01T08:00", EstadoAtencion.REGISTRADA);

		Incidencia i5 = incidencia(zonaB, "2026-11-27T10:00", EstadoAtencion.EN_ATENCION);
		cambio(i5, EstadoAtencion.REGISTRADA, EstadoAtencion.EN_ATENCION, null, "2026-11-27T11:00");
		entityManager.flush();
		entityManager.clear();
	}

	@Test
	void fotoActualCuentaTodasLasFechasPorEstadoYAntiguedad() {
		FotoGestion foto = incidenciaDao.fotoActual(sinFiltros(), AHORA);

		assertEquals(2, foto.registradas());
		assertEquals(2, foto.enAtencion());
		assertEquals(0, foto.resueltas());
		// i3 (6 h), i5 (2 días), i2 (3 días y 4 h), i4 (28 días)
		assertEquals(1, foto.pendientesMenos24h());
		assertEquals(1, foto.pendientes1a3d());
		assertEquals(1, foto.pendientes3a7d());
		assertEquals(1, foto.pendientesMas7d());
	}

	@Test
	void fotoActualAplicaLaZonaPeroNoElEstado() {
		IncidenciaFiltro zonaYEstado = new IncidenciaFiltro(null, null, null, zonaA.getIdZona(), null, null,
				EstadoAtencion.CERRADA);

		FotoGestion foto = incidenciaDao.fotoActual(zonaYEstado, AHORA);

		assertEquals(2, foto.registradas());
		assertEquals(1, foto.enAtencion());
		assertEquals(0, foto.pendientes1a3d());
	}

	@Test
	void eventosDelRangoCuentanCierresYReaperturas() {
		EventosGestion eventos = incidenciaDao.eventosEnRango(RANGO, sinFiltros());

		assertEquals(1, eventos.cerradas());
		assertEquals(1, eventos.reaperturas());
		// Fuera del rango no hay eventos
		EventosGestion antes = incidenciaDao.eventosEnRango(
				new RangoFechas(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)), sinFiltros());
		assertEquals(0, antes.cerradas());
		assertEquals(0, antes.reaperturas());
	}

	@Test
	void tiemposDeLosCasosOcurridosEnElRango() {
		List<TiemposCaso> casos = incidenciaDao.tiemposDeCasos(RANGO, sinFiltros()).stream()
				.sorted(Comparator.comparing(TiemposCaso::fechaRegistro))
				.toList();

		// i4 queda fuera del rango
		assertEquals(4, casos.size());
		TiemposCaso c1 = casos.get(0);
		assertTrue(c1.primeraAtencion().isEqual(lima("2026-11-25T09:00")));
		assertTrue(c1.primeraResolucion().isEqual(lima("2026-11-25T18:00")));
		assertEquals(0, c1.reaperturas());
		TiemposCaso c2 = casos.get(1);
		assertTrue(c2.primeraAtencion().isEqual(lima("2026-11-26T10:00")));
		assertTrue(c2.primeraResolucion().isEqual(lima("2026-11-27T14:00")));
		assertEquals(1, c2.reaperturas());
		TiemposCaso c5 = casos.get(2);
		assertTrue(c5.primeraAtencion().isEqual(lima("2026-11-27T11:00")));
		assertNull(c5.primeraResolucion());
		TiemposCaso c3 = casos.get(3);
		assertNull(c3.primeraAtencion());
		assertEquals(0, c3.reaperturas());
	}

	@Test
	void tiemposAplicanLaZona() {
		IncidenciaFiltro zonaB = new IncidenciaFiltro(null, null, null, this.zonaB.getIdZona(), null, null, null);

		assertEquals(1, incidenciaDao.tiemposDeCasos(RANGO, zonaB).size());
		assertEquals(0, incidenciaDao.eventosEnRango(RANGO, zonaB).cerradas());
	}

	@Test
	void elFiltroDeEstadoSeAplicaAlHistorialYAlDashboard() {
		IncidenciaFiltro enAtencion = new IncidenciaFiltro(null, null, null, null, null, null,
				EstadoAtencion.EN_ATENCION);

		assertEquals(2, incidenciaDao.count(IncidenciaDao.conFiltros(RANGO, enAtencion)));
		// i2 en la zona A e i5 en la zona B
		assertEquals(List.of(1L, 1L),
				incidenciaDao.contarPorZona(RANGO, enAtencion).stream().map(ConteoAgrupado::total).toList());
		assertEquals(2, incidenciaDao.contarPorDia(RANGO, enAtencion).stream().mapToLong(ConteoDiario::total).sum());
		// Sin estado, el volumen del rango es el de siempre: 4 incidencias, sin importar cómo se gestionaron
		IncidenciaFiltro sinEstado = sinFiltros();
		assertEquals(4, incidenciaDao.count(IncidenciaDao.conFiltros(RANGO, sinEstado)));
		assertEquals(1, incidenciaDao.count(IncidenciaDao.conFiltros(RANGO,
				new IncidenciaFiltro(null, null, null, null, null, null, EstadoAtencion.CERRADA))));
	}

	@Test
	void bloquearParaGestionDevuelveLaIncidencia() {
		Incidencia bloqueada = incidenciaDao.findParaGestion(i1.getIdIncidencia()).orElseThrow();

		assertEquals(EstadoAtencion.CERRADA, bloqueada.getEstadoAtencion());
		assertTrue(incidenciaDao.findParaGestion(-1L).isEmpty());
	}

	@Test
	void resolucionesDeVariasIncidenciasEnOrdenCronologico() {
		List<Object[]> filas = incidenciaEstadoDao.buscarResoluciones(List.of(i1.getIdIncidencia(),
				i2.getIdIncidencia()));

		assertEquals(2, filas.size());
		assertEquals(i1.getIdIncidencia(), filas.get(0)[0]);
		assertEquals(ResultadoResolucion.ATENDIDA, filas.get(0)[2]);
		assertEquals(ResultadoResolucion.FALSA_ALARMA, filas.get(1)[2]);
	}

	private static IncidenciaFiltro sinFiltros() {
		return new IncidenciaFiltro(null, null, null, null, null, null, null);
	}

	private static OffsetDateTime lima(String fechaHora) {
		return OffsetDateTime.parse(fechaHora + ":00-05:00");
	}

	private Zona zona(String nombre) {
		Zona zona = new Zona();
		zona.setNombreZona(nombre);
		zona.setDepartamento("Lima");
		zona.setProvincia("Lima");
		zona.setDistrito("Miraflores");
		entityManager.persist(zona);
		return zona;
	}

	// Incidencia ocurrida y registrada en "fechaHora", con su estado inicial y el estado actual indicado
	private Incidencia incidencia(Zona zona, String fechaHora, EstadoAtencion estadoActual) {
		Incidencia nueva = new Incidencia();
		nueva.setFechaHora(lima(fechaHora));
		nueva.setDescripcion("Prueba");
		nueva.setZona(zona);
		nueva.setTipoEvento(tipo);
		nueva.setNivelGravedad(nivel);
		nueva.setUsuario(supervisor);
		entityManager.persist(nueva);
		entityManager.flush();
		entityManager.createNativeQuery(
				"UPDATE incidencia SET fecha_registro = :registro, estado_atencion = :estado WHERE id_incidencia = :id")
				.setParameter("registro", lima(fechaHora))
				.setParameter("estado", estadoActual.name())
				.setParameter("id", nueva.getIdIncidencia())
				.executeUpdate();
		cambio(nueva, null, EstadoAtencion.REGISTRADA, null, fechaHora);
		return nueva;
	}

	private void cambio(Incidencia incidencia, EstadoAtencion anterior, EstadoAtencion nuevo,
			ResultadoResolucion resultado, String fechaHora) {
		entityManager.createNativeQuery("INSERT INTO incidencia_estado (id_incidencia, estado_anterior, estado_nuevo,"
				+ " resultado, comentario, fecha_hora, id_usuario) VALUES (:id, :anterior, :nuevo, :resultado,"
				+ " :comentario, :fecha, :usuario)")
				.setParameter("id", incidencia.getIdIncidencia())
				.setParameter("anterior", anterior != null ? anterior.name() : null)
				.setParameter("nuevo", nuevo.name())
				.setParameter("resultado", resultado != null ? resultado.name() : null)
				.setParameter("comentario", anterior != null ? COMENTARIO : null)
				.setParameter("fecha", lima(fechaHora))
				.setParameter("usuario", supervisor.getIdUsuario())
				.executeUpdate();
	}

}
