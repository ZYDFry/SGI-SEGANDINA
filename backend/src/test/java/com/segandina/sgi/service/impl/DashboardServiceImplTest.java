package com.segandina.sgi.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import com.segandina.sgi.config.RelojConfig;
import com.segandina.sgi.dao.ConteoAgrupado;
import com.segandina.sgi.dao.ConteoDiario;
import com.segandina.sgi.dao.DespliegueZonaDao;
import com.segandina.sgi.dao.GestionEstadisticasDao.EventosGestion;
import com.segandina.sgi.dao.GestionEstadisticasDao.FotoGestion;
import com.segandina.sgi.dao.GestionEstadisticasDao.TiemposCaso;
import com.segandina.sgi.dao.IncidenciaDao;
import com.segandina.sgi.dao.NivelGravedadDao;
import com.segandina.sgi.dto.request.Agrupacion;
import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.Periodo;
import com.segandina.sgi.dto.request.RangoFechas;
import com.segandina.sgi.dto.response.CargaZonaResponse;
import com.segandina.sgi.dto.response.ConteoResponse;
import com.segandina.sgi.dto.response.DespliegueZonaResponse;
import com.segandina.sgi.dto.response.GestionKpisResponse;
import com.segandina.sgi.dto.response.KpisResponse;
import com.segandina.sgi.dto.response.SerieTiempoResponse;
import com.segandina.sgi.dto.response.SerieTiempoResponse.Punto;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.model.DespliegueZona;
import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.NivelGravedad;

/**
 * Pruebas del dashboard (RF-05 y RF-07) con DAO simulados y un reloj fijo el sábado 24-oct-2026 en Lima.
 */
class DashboardServiceImplTest {

	private static final Clock RELOJ = Clock.fixed(OffsetDateTime.parse("2026-10-24T10:00:00-05:00").toInstant(),
			RelojConfig.ZONA_LIMA);

	private IncidenciaDao incidenciaDao;
	private NivelGravedadDao nivelGravedadDao;
	private DespliegueZonaDao despliegueZonaDao;
	private DashboardServiceImpl dashboardService;

	@BeforeEach
	void preparar() {
		incidenciaDao = mock(IncidenciaDao.class);
		nivelGravedadDao = mock(NivelGravedadDao.class);
		despliegueZonaDao = mock(DespliegueZonaDao.class);
		dashboardService = new DashboardServiceImpl(incidenciaDao, nivelGravedadDao, despliegueZonaDao, RELOJ);
	}

	@Test
	void serieSinDatosDevuelveTodosLosDiasEnCero() {
		when(incidenciaDao.contarPorDia(any(), any())).thenReturn(List.of());

		SerieTiempoResponse serie = dashboardService.incidenciasPorTiempo(filtro(Periodo.ULTIMOS_7_DIAS), null);

		assertEquals(Agrupacion.DIA, serie.agrupacion());
		assertEquals(7, serie.puntos().size());
		assertTrue(serie.puntos().stream().allMatch(p -> p.total() == 0));
		assertEquals(LocalDate.of(2026, 10, 18), serie.puntos().get(0).inicio());
		assertEquals(LocalDate.of(2026, 10, 24), serie.puntos().get(6).fin());
	}

	@Test
	void serieDiariaRellenaLosHuecosConCero() {
		RangoFechas rango = new RangoFechas(LocalDate.of(2026, 10, 18), LocalDate.of(2026, 10, 24));
		when(incidenciaDao.contarPorDia(eq(rango), any())).thenReturn(List.of(
				new ConteoDiario(LocalDate.of(2026, 10, 18), 3),
				new ConteoDiario(LocalDate.of(2026, 10, 21), 1)));

		List<Long> totales = dashboardService.incidenciasPorTiempo(filtro(Periodo.ULTIMOS_7_DIAS), null).puntos()
				.stream().map(Punto::total).toList();

		assertEquals(List.of(3L, 0L, 0L, 1L, 0L, 0L, 0L), totales);
	}

	@Test
	void serieSemanalRecortaLaPrimeraYLaUltimaSemanaAlRango() {
		// Jueves 1-oct a sábado 24-oct: semanas de lunes a domingo
		IncidenciaFiltro filtro = personalizado("2026-10-01", "2026-10-24");
		when(incidenciaDao.contarPorDia(any(), any())).thenReturn(List.of(
				new ConteoDiario(LocalDate.of(2026, 10, 4), 2),
				new ConteoDiario(LocalDate.of(2026, 10, 5), 5),
				new ConteoDiario(LocalDate.of(2026, 10, 24), 1)));

		SerieTiempoResponse serie = dashboardService.incidenciasPorTiempo(filtro, Agrupacion.SEMANA);

		assertEquals(List.of(
				new Punto(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 4), 2),
				new Punto(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 11), 5),
				new Punto(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 18), 0),
				new Punto(LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 24), 1)), serie.puntos());
	}

	@Test
	void serieMensualCruzaElAnioYRespetaFebreroBisiesto() {
		IncidenciaFiltro filtro = personalizado("2027-12-15", "2028-03-10");
		when(incidenciaDao.contarPorDia(any(), any())).thenReturn(List.of(
				new ConteoDiario(LocalDate.of(2027, 12, 31), 4),
				new ConteoDiario(LocalDate.of(2028, 2, 29), 2)));

		SerieTiempoResponse serie = dashboardService.incidenciasPorTiempo(filtro, Agrupacion.MES);

		assertEquals(List.of(
				new Punto(LocalDate.of(2027, 12, 15), LocalDate.of(2027, 12, 31), 4),
				new Punto(LocalDate.of(2028, 1, 1), LocalDate.of(2028, 1, 31), 0),
				new Punto(LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29), 2),
				new Punto(LocalDate.of(2028, 3, 1), LocalDate.of(2028, 3, 10), 0)), serie.puntos());
	}

	@Test
	void agrupacionPorDefectoDependeDelLargoDelRango() {
		when(incidenciaDao.contarPorDia(any(), any())).thenReturn(List.of());

		assertEquals(Agrupacion.DIA, agrupacionUsada("2026-10-01", "2026-10-31"));
		assertEquals(Agrupacion.SEMANA, agrupacionUsada("2026-10-01", "2026-11-01"));
		assertEquals(Agrupacion.SEMANA, agrupacionUsada("2026-01-01", "2026-06-29"));
		assertEquals(Agrupacion.MES, agrupacionUsada("2026-01-01", "2026-06-30"));
	}

	@Test
	void rangoInvalidoNoConsultaLaBd() {
		assertThrows(ReglaNegocioException.class,
				() -> dashboardService.incidenciasPorTiempo(personalizado("2026-10-10", "2026-10-01"), null));
		assertThrows(ReglaNegocioException.class,
				() -> dashboardService.kpis(personalizado("2025-01-01", "2026-10-01")));
		verifyNoInteractions(incidenciaDao);
	}

	@Test
	@SuppressWarnings("unchecked")
	void kpisCompletanLosNivelesSinIncidenciasConCero() {
		when(incidenciaDao.count(any(Specification.class))).thenReturn(2L, 15L);
		when(incidenciaDao.contarPorNivel(any(), any())).thenReturn(List.of(
				new ConteoAgrupado(3L, "Alta", 10), new ConteoAgrupado(1L, "Baja", 5)));
		when(nivelGravedadDao.findAll(any(Sort.class))).thenReturn(List.of(
				nivel(1, "Baja", 1, true), nivel(2, "Media", 2, true), nivel(3, "Alta", 3, true),
				nivel(4, "Crítica", 4, false)));

		KpisResponse kpis = dashboardService.kpis(filtro(null));

		assertEquals(LocalDate.of(2026, 9, 25), kpis.desde());
		assertEquals(LocalDate.of(2026, 10, 24), kpis.hasta());
		assertEquals(2, kpis.incidenciasHoy());
		assertEquals(15, kpis.incidenciasPeriodo());
		// "Crítica" está inactivo y sin incidencias: no se muestra
		assertEquals(List.of(
				new KpisResponse.ConteoGravedad((short) 1, "Baja", (short) 1, 5),
				new KpisResponse.ConteoGravedad((short) 2, "Media", (short) 2, 0),
				new KpisResponse.ConteoGravedad((short) 3, "Alta", (short) 3, 10)), kpis.porGravedad());
	}

	@Test
	@SuppressWarnings("unchecked")
	void kpisComparanConElPeriodoAnteriorDelMismoLargo() {
		RangoFechas semana = new RangoFechas(LocalDate.of(2026, 10, 18), LocalDate.of(2026, 10, 24));
		RangoFechas anterior = new RangoFechas(LocalDate.of(2026, 10, 11), LocalDate.of(2026, 10, 17));
		assertEquals(anterior, semana.anterior());
		// Hoy, el rango y el anterior, en ese orden
		when(incidenciaDao.count(any(Specification.class))).thenReturn(1L, 12L, 8L);
		when(incidenciaDao.contarPorNivel(any(), any())).thenReturn(List.of());
		when(nivelGravedadDao.findAll(any(Sort.class))).thenReturn(List.of());

		KpisResponse kpis = dashboardService.kpis(filtro(Periodo.ULTIMOS_7_DIAS));

		assertEquals(12, kpis.incidenciasPeriodo());
		assertEquals(8, kpis.incidenciasPeriodoAnterior());
		assertEquals(LocalDate.of(2026, 10, 11), kpis.desdeAnterior());
		assertEquals(LocalDate.of(2026, 10, 17), kpis.hastaAnterior());
	}

	@Test
	void periodoAnteriorDeUnRangoPersonalizadoCruzaElMes() {
		RangoFechas rango = new RangoFechas(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 10));

		assertEquals(new RangoFechas(LocalDate.of(2026, 2, 19), LocalDate.of(2026, 2, 28)), rango.anterior());
	}

	@Test
	void cargaPorZonaCalculaIncidenciasPorVigilanteYOrdenaPorCarga() {
		when(despliegueZonaDao.findAll(any(Sort.class))).thenReturn(List.of(
				new DespliegueZona(2, "Almacén Callao", 0L, 0L), new DespliegueZona(1, "Sede Miraflores", 2L, 1L),
				new DespliegueZona(4, "Planta Ate", 4L, 0L), new DespliegueZona(5, "Oficina Surco", 0L, 0L)));
		// La zona 3 está inactiva (no está en la vista) pero tiene incidencias en el rango
		when(incidenciaDao.contarPorZona(any(), any())).thenReturn(List.of(
				new ConteoAgrupado(1L, "Sede Miraflores", 7), new ConteoAgrupado(2L, "Almacén Callao", 5),
				new ConteoAgrupado(3L, "Zona Antigua", 2), new ConteoAgrupado(4L, "Planta Ate", 2)));

		List<CargaZonaResponse> carga = dashboardService.cargaPorZona(filtro(Periodo.ULTIMOS_7_DIAS));

		assertEquals(List.of(
				new CargaZonaResponse(2, "Almacén Callao", 5, 0, null, 0),
				new CargaZonaResponse(3, "Zona Antigua", 2, 0, null, 0),
				new CargaZonaResponse(1, "Sede Miraflores", 7, 2, 3.5, 1),
				new CargaZonaResponse(4, "Planta Ate", 2, 4, 0.5, 0),
				new CargaZonaResponse(5, "Oficina Surco", 0, 0, null, 0)), carga);
	}

	@Test
	void cargaPorZonaConZonaFiltradaDevuelveSoloEsaZona() {
		IncidenciaFiltro filtro = new IncidenciaFiltro(Periodo.HOY, null, null, 1, null, null, null);
		when(despliegueZonaDao.findAll(any(Sort.class))).thenReturn(List.of(
				new DespliegueZona(2, "Almacén Callao", 1L, 0L), new DespliegueZona(1, "Sede Miraflores", 3L, 0L)));
		when(incidenciaDao.contarPorZona(any(), eq(filtro))).thenReturn(List.of(
				new ConteoAgrupado(1L, "Sede Miraflores", 1)));

		assertEquals(List.of(new CargaZonaResponse(1, "Sede Miraflores", 1, 3, 0.33, 0)),
				dashboardService.cargaPorZona(filtro));
	}

	@Test
	void conteosPorZonaYTipoUsanElRangoResuelto() {
		RangoFechas hoy = new RangoFechas(LocalDate.of(2026, 10, 24), LocalDate.of(2026, 10, 24));
		IncidenciaFiltro filtro = new IncidenciaFiltro(Periodo.HOY, null, null, 1, null, null, null);
		when(incidenciaDao.contarPorZona(hoy, filtro)).thenReturn(List.of(new ConteoAgrupado(1L, "Sede Miraflores", 4)));
		when(incidenciaDao.contarPorTipo(hoy, filtro)).thenReturn(List.of());

		assertEquals(List.of(new ConteoResponse(1L, "Sede Miraflores", 4)), dashboardService.incidenciasPorZona(filtro));
		assertEquals(List.of(), dashboardService.incidenciasPorTipo(filtro));
	}

	@Test
	void despliegueMapeaLaVista() {
		when(despliegueZonaDao.findAll(any(Sort.class))).thenReturn(List.of(
				new DespliegueZona(2, "Almacén Callao", 0L, 0L), new DespliegueZona(1, "Sede Miraflores", 3L, 0L)));

		assertEquals(List.of(new DespliegueZonaResponse(2, "Almacén Callao", 0, 0),
				new DespliegueZonaResponse(1, "Sede Miraflores", 3, 0)), dashboardService.despliegue());
	}

	private Agrupacion agrupacionUsada(String desde, String hasta) {
		return dashboardService.incidenciasPorTiempo(personalizado(desde, hasta), null).agrupacion();
	}

	private static IncidenciaFiltro filtro(Periodo periodo) {
		return new IncidenciaFiltro(periodo, null, null, null, null, null, null);
	}

	// --- Gestión del caso (RF-10) ---

	@Test
	void gestionCalculaFotoEventosMedianasPromedioYTasa() {
		IncidenciaFiltro filtro = filtro(Periodo.ULTIMOS_7_DIAS);
		RangoFechas rango = RangoFechas.resolver(Periodo.ULTIMOS_7_DIAS, null, null, RELOJ);
		OffsetDateTime ahora = OffsetDateTime.now(RELOJ);
		when(incidenciaDao.fotoActual(filtro, ahora)).thenReturn(new FotoGestion(2, 3, 1, 1, 2, 0, 2));
		when(incidenciaDao.eventosEnRango(rango, filtro)).thenReturn(new EventosGestion(4, 1));
		OffsetDateTime registro = ahora.minusDays(3);
		when(incidenciaDao.tiemposDeCasos(rango, filtro)).thenReturn(List.of(
				// Atendida a la 1 h, resuelta a las 10 h y reabierta
				new TiemposCaso(registro, registro.plusHours(1), registro.plusHours(10), 1),
				// Atendida a las 2 h, resuelta a las 30 h
				new TiemposCaso(registro, registro.plusHours(2), registro.plusHours(30), 0),
				// Atendida a las 4 h, sin resolver
				new TiemposCaso(registro, registro.plusHours(4), null, 0),
				// Sin atender
				new TiemposCaso(registro, null, null, 0)));

		GestionKpisResponse kpis = dashboardService.gestion(filtro);

		assertEquals(LocalDate.of(2026, 10, 18), kpis.desde());
		assertEquals(5, kpis.pendientesAhora());
		assertEquals(2, kpis.registradasSinAtender());
		assertEquals(3, kpis.enAtencion());
		assertEquals(1, kpis.resueltasSinCerrar());
		assertEquals(4, kpis.cerradasEnPeriodo());
		assertEquals(1, kpis.reaperturasEnPeriodo());
		// Atención: 1, 2 y 4 h → mediana 2 (impar)
		assertEquals(2.0, kpis.medianaHorasPrimeraAtencion());
		// Resolución: 10 y 30 h → mediana 20 (par), promedio 20
		assertEquals(20.0, kpis.medianaHorasResolucion());
		assertEquals(20.0, kpis.promedioHorasResolucion());
		// 1 reabierta de 2 resueltas
		assertEquals(0.5, kpis.tasaReapertura());
		assertEquals(List.of("MENOS_24H", "DE_1_A_3_DIAS", "DE_3_A_7_DIAS", "MAS_7_DIAS"),
				kpis.antiguedadPendientes().stream().map(GestionKpisResponse.TramoAntiguedad::tramo).toList());
		assertEquals(List.of(1L, 2L, 0L, 2L),
				kpis.antiguedadPendientes().stream().map(GestionKpisResponse.TramoAntiguedad::total).toList());
	}

	@Test
	void gestionSinCasosDejaLosTiemposYLaTasaEnNull() {
		IncidenciaFiltro filtro = filtro(Periodo.HOY);
		when(incidenciaDao.fotoActual(eq(filtro), any())).thenReturn(new FotoGestion(0, 0, 0, 0, 0, 0, 0));
		when(incidenciaDao.eventosEnRango(any(), eq(filtro))).thenReturn(new EventosGestion(0, 0));
		when(incidenciaDao.tiemposDeCasos(any(), eq(filtro))).thenReturn(List.of());

		GestionKpisResponse kpis = dashboardService.gestion(filtro);

		assertEquals(0, kpis.pendientesAhora());
		assertNull(kpis.medianaHorasPrimeraAtencion());
		assertNull(kpis.medianaHorasResolucion());
		assertNull(kpis.promedioHorasResolucion());
		assertNull(kpis.tasaReapertura());
	}

	@Test
	void gestionIgnoraElFiltroDeEstadoPeroPasaElRestoAlDao() {
		// El DAO recibe el mismo filtro y no aplica "estado": lo verifica GestionEstadisticasDaoTest
		IncidenciaFiltro filtro = new IncidenciaFiltro(Periodo.HOY, null, null, 2, null, null, EstadoAtencion.CERRADA);
		when(incidenciaDao.fotoActual(eq(filtro), any())).thenReturn(new FotoGestion(1, 0, 0, 1, 0, 0, 0));
		when(incidenciaDao.eventosEnRango(any(), eq(filtro))).thenReturn(new EventosGestion(0, 0));
		when(incidenciaDao.tiemposDeCasos(any(), eq(filtro))).thenReturn(List.of());

		assertEquals(1, dashboardService.gestion(filtro).registradasSinAtender());
	}

	@Test
	void medianaDeValoresParesImparesYRedondeo() {
		assertNull(DashboardServiceImpl.mediana(List.of()));
		assertEquals(5.0, DashboardServiceImpl.mediana(List.of(5.0)));
		assertEquals(3.0, DashboardServiceImpl.mediana(List.of(9.0, 1.0, 3.0)));
		assertEquals(2.5, DashboardServiceImpl.mediana(List.of(4.0, 1.0, 2.0, 3.0)));
		assertEquals(0.33, DashboardServiceImpl.mediana(List.of(1.0 / 3)));
	}

	private static IncidenciaFiltro personalizado(String desde, String hasta) {
		return new IncidenciaFiltro(Periodo.PERSONALIZADO, LocalDate.parse(desde), LocalDate.parse(hasta), null, null,
				null, null);
	}

	private static NivelGravedad nivel(int id, String nombre, int orden, boolean activo) {
		NivelGravedad nivel = new NivelGravedad();
		nivel.setIdNivelGravedad((short) id);
		nivel.setNombreNivel(nombre);
		nivel.setOrden((short) orden);
		nivel.setEstadoActivo(activo);
		return nivel;
	}

}
