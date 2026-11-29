package com.segandina.sgi.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import com.segandina.sgi.config.RelojConfig;
import com.segandina.sgi.dao.AsignacionTemporalDao;
import com.segandina.sgi.dao.UsuarioDao;
import com.segandina.sgi.dao.ZonaDao;
import com.segandina.sgi.dto.request.AsignacionTemporalRequest;
import com.segandina.sgi.dto.response.AsignacionTemporalResponse;
import com.segandina.sgi.exception.ParametroInvalidoException;
import com.segandina.sgi.exception.RecursoNoEncontradoException;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.model.AccionAuditoria;
import com.segandina.sgi.model.AsignacionTemporal;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;
import com.segandina.sgi.service.AsignacionTemporalService;
import com.segandina.sgi.service.AsignacionTemporalService.ZonaEfectiva;
import com.segandina.sgi.service.AuditoriaService;
import com.segandina.sgi.service.UsuarioService;

/**
 * Pruebas de las coberturas temporales (RF-07, CP-148 a CP-153) con DAO y auditoría simulados y un reloj fijo:
 * reglas de creación, solapamientos, cancelación, listado y zona efectiva.
 */
class AsignacionTemporalServiceImplTest {

	private static final long ID_SUPERVISOR = 3L;
	private static final long ID_VIGILANTE = 7L;
	private static final int ID_BASE = 1;
	private static final int ID_CUBIERTA = 2;
	private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-11-29T10:00:00-05:00");
	private static final String MOTIVO = "Reemplazo por descanso médico";

	private AsignacionTemporalDao asignacionTemporalDao;
	private UsuarioDao usuarioDao;
	private ZonaDao zonaDao;
	private AuditoriaService auditoriaService;
	private AsignacionTemporalServiceImpl servicio;

	private Usuario supervisor;
	private Usuario vigilante;
	private Zona base;
	private Zona cubierta;

	@BeforeEach
	void preparar() {
		asignacionTemporalDao = mock(AsignacionTemporalDao.class);
		usuarioDao = mock(UsuarioDao.class);
		zonaDao = mock(ZonaDao.class);
		auditoriaService = mock(AuditoriaService.class);
		Clock reloj = Clock.fixed(Instant.from(AHORA), RelojConfig.ZONA_LIMA);
		servicio = new AsignacionTemporalServiceImpl(asignacionTemporalDao, usuarioDao, zonaDao, auditoriaService,
				reloj);

		base = zona(ID_BASE, "Sede Miraflores");
		cubierta = zona(ID_CUBIERTA, "Almacén Callao");
		supervisor = usuario(ID_SUPERVISOR, "Supervisor", "Ana", "Torres", null);
		vigilante = usuario(ID_VIGILANTE, UsuarioService.ROL_VIGILANTE, "Luis", "Rojas", base);

		when(usuarioDao.findById(ID_SUPERVISOR)).thenReturn(Optional.of(supervisor));
		when(usuarioDao.findById(ID_VIGILANTE)).thenReturn(Optional.of(vigilante));
		when(zonaDao.findById(ID_BASE)).thenReturn(Optional.of(base));
		when(zonaDao.findById(ID_CUBIERTA)).thenReturn(Optional.of(cubierta));
		// Simula el id que asigna la BD al insertar
		when(asignacionTemporalDao.save(any(AsignacionTemporal.class))).thenAnswer(invocacion -> {
			AsignacionTemporal asignacion = invocacion.getArgument(0);
			if (asignacion.getIdAsignacionTemporal() == null) {
				ReflectionTestUtils.setField(asignacion, "idAsignacionTemporal", 40L);
			}
			return asignacion;
		});
	}

	// --- Crear (CP-148, CP-149) ---

	@Test
	void creaUnaCoberturaConElUsuarioDelTokenYAudita() {
		AsignacionTemporalResponse respuesta = servicio.crear(
				request(AHORA.plusHours(1), AHORA.plusDays(3), "  " + MOTIVO + "  "), ID_SUPERVISOR);

		ArgumentCaptor<AsignacionTemporal> guardada = ArgumentCaptor.forClass(AsignacionTemporal.class);
		verify(asignacionTemporalDao).save(guardada.capture());
		assertSame(vigilante, guardada.getValue().getUsuario());
		assertSame(cubierta, guardada.getValue().getZona());
		assertSame(supervisor, guardada.getValue().getUsuarioRegistro());
		assertEquals(MOTIVO, guardada.getValue().getMotivo());
		// La zona base del vigilante no cambia
		assertSame(base, vigilante.getZona());

		assertEquals(40L, respuesta.idAsignacion());
		assertEquals(AsignacionTemporalResponse.Estado.PROGRAMADA, respuesta.estado());
		assertEquals(ID_BASE, respuesta.idZonaBase());
		assertEquals(ID_CUBIERTA, respuesta.idZona());
		assertEquals("Ana Torres", respuesta.registradoPor());

		Map<String, Object> detalle = detalleAuditado(AccionAuditoria.ASIGNAR_TEMPORAL);
		assertEquals(40L, detalle.get("idAsignacion"));
		assertEquals(ID_VIGILANTE, detalle.get("idUsuario"));
		assertEquals(Map.of("idZona", ID_BASE, "nombreZona", "Sede Miraflores"), detalle.get("zonaBase"));
		assertEquals(Map.of("idZona", ID_CUBIERTA, "nombreZona", "Almacén Callao"), detalle.get("zonaCubierta"));
		assertEquals("2026-11-29T11:00:00-05:00", detalle.get("desde"));
		assertEquals(MOTIVO, detalle.get("motivo"));
	}

	@Test
	void coberturaQueEmpiezaAhoraQuedaVigente() {
		AsignacionTemporalResponse respuesta = servicio.crear(request(AHORA, AHORA.plusHours(8), MOTIVO),
				ID_SUPERVISOR);

		assertEquals(AsignacionTemporalResponse.Estado.VIGENTE, respuesta.estado());
	}

	@Test
	void aceptaDosMinutosDeDesfaseEnElInicio() {
		servicio.crear(request(AHORA.minusMinutes(2), AHORA.plusHours(8), MOTIVO), ID_SUPERVISOR);

		verify(asignacionTemporalDao).save(any());
	}

	@Test
	void inicioEnElPasadoSeRechaza() {
		ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
				() -> servicio.crear(request(AHORA.minusMinutes(3), AHORA.plusHours(8), MOTIVO), ID_SUPERVISOR));

		assertEquals("desde", ex.getCampo());
		assertEquals(AsignacionTemporalService.DESDE_EN_EL_PASADO, ex.getMessage());
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void finIgualOAnteriorAlInicioSeRechaza() {
		for (OffsetDateTime hasta : List.of(AHORA.plusHours(1), AHORA)) {
			ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
					() -> servicio.crear(request(AHORA.plusHours(1), hasta, MOTIVO), ID_SUPERVISOR));
			assertEquals("hasta", ex.getCampo());
			assertEquals(AsignacionTemporalService.HASTA_NO_POSTERIOR, ex.getMessage());
		}
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void masDe31DiasSeRechazaYJusto31SeAcepta() {
		OffsetDateTime desde = AHORA.plusHours(1);
		ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
				() -> servicio.crear(request(desde, desde.plusDays(31).plusMinutes(1), MOTIVO), ID_SUPERVISOR));
		assertEquals(AsignacionTemporalService.DURACION_EXCEDIDA, ex.getMessage());
		verify(asignacionTemporalDao, never()).save(any());

		servicio.crear(request(desde, desde.plusDays(31), MOTIVO), ID_SUPERVISOR);
		verify(asignacionTemporalDao).save(any());
	}

	@Test
	void motivoCortoSeRechaza() {
		ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
				() -> servicio.crear(request(AHORA.plusHours(1), AHORA.plusHours(8), "  Corto   "), ID_SUPERVISOR));

		assertEquals("motivo", ex.getCampo());
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void zonaIgualALaBaseSeRechaza() {
		ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class, () -> servicio.crear(
				new AsignacionTemporalRequest(ID_VIGILANTE, ID_BASE, AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO),
				ID_SUPERVISOR));

		assertEquals("idZona", ex.getCampo());
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void zonaInactivaOInexistenteSeRechaza() {
		cubierta.setEstadoActivo(false);
		ReglaNegocioException inactiva = assertThrows(ReglaNegocioException.class,
				() -> servicio.crear(request(AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO), ID_SUPERVISOR));
		assertEquals(AsignacionTemporalService.ZONA_INVALIDA, inactiva.getMessage());

		when(zonaDao.findById(99)).thenReturn(Optional.empty());
		ReglaNegocioException inexistente = assertThrows(ReglaNegocioException.class, () -> servicio.crear(
				new AsignacionTemporalRequest(ID_VIGILANTE, 99, AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO),
				ID_SUPERVISOR));
		assertEquals(AsignacionTemporalService.ZONA_INVALIDA, inexistente.getMessage());
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void vigilanteInactivoSeRechaza() {
		vigilante.setEstadoActivo(false);

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
				() -> servicio.crear(request(AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO), ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.VIGILANTE_INACTIVO, ex.getMessage());
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void soloSeAsignaAVigilantes() {
		Usuario otroSupervisor = usuario(8L, "Supervisor", "Eva", "Paz", base);
		when(usuarioDao.findById(8L)).thenReturn(Optional.of(otroSupervisor));

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> servicio.crear(
				new AsignacionTemporalRequest(8L, ID_CUBIERTA, AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO),
				ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.SOLO_VIGILANTES, ex.getMessage());
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void vigilanteInexistenteDevuelveNoEncontrado() {
		when(usuarioDao.findById(99L)).thenReturn(Optional.empty());

		assertThrows(RecursoNoEncontradoException.class, () -> servicio.crear(
				new AsignacionTemporalRequest(99L, ID_CUBIERTA, AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO),
				ID_SUPERVISOR));
		verificarQueNoSeGuardoNiAudito();
	}

	@Test
	void coberturaQueSeCruzaConOtraSeRechaza() {
		OffsetDateTime desde = AHORA.plusDays(1);
		OffsetDateTime hasta = AHORA.plusDays(2);
		when(asignacionTemporalDao.existsSolapada(ID_VIGILANTE, desde, hasta)).thenReturn(true);

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
				() -> servicio.crear(request(desde, hasta, MOTIVO), ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.SOLAPADA, ex.getMessage());
		verify(asignacionTemporalDao, never()).save(any());
		verifyNoInteractions(auditoriaService);
	}

	@Test
	void solapamientoDetectadoPorLaBaseDeDatosResponde400() {
		// Dos creaciones simultáneas: la restricción EXCLUDE rechaza la segunda
		when(asignacionTemporalDao.save(any())).thenThrow(new DataIntegrityViolationException("exc_asig_temp_solapada"));

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
				() -> servicio.crear(request(AHORA.plusHours(1), AHORA.plusHours(8), MOTIVO), ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.SOLAPADA, ex.getMessage());
		verifyNoInteractions(auditoriaService);
	}

	// --- Cancelar ---

	@Test
	void cancelaUnaCoberturaVigenteYAudita() {
		AsignacionTemporal vigente = existente(AHORA.minusHours(2), AHORA.plusHours(6));

		AsignacionTemporalResponse respuesta = servicio.cancelar(40L, ID_SUPERVISOR);

		assertEquals(AHORA, vigente.getFechaCancelacion());
		assertSame(supervisor, vigente.getUsuarioCancelacion());
		// No se acorta la vigencia: la cancelación queda aparte
		assertEquals(AHORA.plusHours(6), vigente.getHasta());
		assertEquals(AsignacionTemporalResponse.Estado.CANCELADA, respuesta.estado());
		verify(asignacionTemporalDao).save(vigente);

		Map<String, Object> detalle = detalleAuditado(AccionAuditoria.CANCELAR_ASIGNACION_TEMPORAL);
		assertEquals(40L, detalle.get("idAsignacion"));
		assertEquals(ID_VIGILANTE, detalle.get("idUsuario"));
		assertEquals("2026-11-29T16:00:00-05:00", detalle.get("hastaOriginal"));
		assertEquals("2026-11-29T10:00:00-05:00", detalle.get("fechaCancelacion"));
	}

	@Test
	void cancelaUnaCoberturaProgramada() {
		AsignacionTemporal programada = existente(AHORA.plusDays(1), AHORA.plusDays(2));

		servicio.cancelar(40L, ID_SUPERVISOR);

		assertEquals(AHORA, programada.getFechaCancelacion());
	}

	@Test
	void noSeCancelaDosVeces() {
		AsignacionTemporal cancelada = existente(AHORA.plusDays(1), AHORA.plusDays(2));
		cancelada.cancelar(supervisor, AHORA.minusHours(1));

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> servicio.cancelar(40L, ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.YA_CANCELADA, ex.getMessage());
		verify(asignacionTemporalDao, never()).save(any());
		verifyNoInteractions(auditoriaService);
	}

	@Test
	void noSeCancelaUnaCoberturaVencida() {
		// "hasta" es exclusivo: a esa hora ya venció
		existente(AHORA.minusDays(2), AHORA);

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> servicio.cancelar(40L, ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.YA_VENCIDA, ex.getMessage());
		verify(asignacionTemporalDao, never()).save(any());
		verifyNoInteractions(auditoriaService);
	}

	@Test
	void cancelarUnaInexistenteDevuelveNoEncontrado() {
		when(asignacionTemporalDao.findParaCancelar(99L)).thenReturn(Optional.empty());

		RecursoNoEncontradoException ex = assertThrows(RecursoNoEncontradoException.class,
				() -> servicio.cancelar(99L, ID_SUPERVISOR));

		assertEquals(AsignacionTemporalService.NO_EXISTE, ex.getMessage());
	}

	// --- Listar ---

	@Test
	void listaPorZonaPorVigilanteOTodas() {
		AsignacionTemporal vigente = asignacion(AHORA.minusHours(1), AHORA.plusHours(5));
		AsignacionTemporal programada = asignacion(AHORA.plusDays(1), AHORA.plusDays(2));
		when(asignacionTemporalDao.findVigentesYProgramadasDeZona(ID_CUBIERTA, AHORA))
				.thenReturn(List.of(vigente, programada));
		when(asignacionTemporalDao.findVigentesYProgramadasDeUsuario(ID_VIGILANTE, AHORA)).thenReturn(List.of(vigente));
		when(asignacionTemporalDao.findVigentesYProgramadas(AHORA)).thenReturn(List.of(programada));

		List<AsignacionTemporalResponse> porZona = servicio.listar(ID_CUBIERTA, null);
		assertEquals(List.of(AsignacionTemporalResponse.Estado.VIGENTE, AsignacionTemporalResponse.Estado.PROGRAMADA),
				porZona.stream().map(AsignacionTemporalResponse::estado).toList());
		assertEquals("Luis Rojas", porZona.get(0).nombreVigilante());
		assertEquals(1, servicio.listar(null, ID_VIGILANTE).size());
		assertEquals(1, servicio.listar(null, null).size());
		// Con los dos filtros, la consulta por zona se acota al vigilante
		assertEquals(0, servicio.listar(ID_CUBIERTA, 99L).size());
	}

	// --- Zona efectiva (CP-150, CP-151) ---

	@Test
	void sinCoberturaLaZonaEfectivaEsLaBase() {
		when(asignacionTemporalDao.findVigentes(ID_VIGILANTE, AHORA)).thenReturn(List.of());

		ZonaEfectiva efectiva = servicio.zonaEfectiva(vigilante);

		assertSame(base, efectiva.zona());
		assertFalse(efectiva.enCobertura());
		assertTrue(servicio.coberturaVigente(ID_VIGILANTE).isEmpty());
	}

	@Test
	void conCoberturaVigenteLaZonaEfectivaEsLaCubierta() {
		AsignacionTemporal vigente = asignacion(AHORA.minusHours(1), AHORA.plusHours(5));
		when(asignacionTemporalDao.findVigentes(ID_VIGILANTE, AHORA)).thenReturn(List.of(vigente));

		ZonaEfectiva efectiva = servicio.zonaEfectiva(vigilante);

		assertSame(cubierta, efectiva.zona());
		assertSame(vigente, efectiva.cobertura());
		assertEquals(ID_CUBIERTA, servicio.coberturaVigente(ID_VIGILANTE).orElseThrow().idZona());
	}

	@Test
	void coberturasVigentesDeVariosEnUnaConsulta() {
		AsignacionTemporal vigente = asignacion(AHORA.minusHours(1), AHORA.plusHours(5));
		when(asignacionTemporalDao.findVigentesDe(List.of(ID_VIGILANTE, 8L), AHORA)).thenReturn(List.of(vigente));

		var coberturas = servicio.coberturasVigentes(List.of(ID_VIGILANTE, 8L));

		assertEquals(ID_CUBIERTA, coberturas.get(ID_VIGILANTE).idZona());
		assertNull(coberturas.get(8L));
		assertEquals(Map.of(), servicio.coberturasVigentes(List.of()));
	}

	@Test
	void vigenciaAntesDuranteYDespues() {
		AsignacionTemporal cobertura = asignacion(AHORA, AHORA.plusHours(8));

		// Antes: programada, no vigente
		assertTrue(cobertura.estaProgramada(AHORA.minusSeconds(1)));
		assertFalse(cobertura.estaVigente(AHORA.minusSeconds(1)));
		// Durante (el inicio está incluido)
		assertTrue(cobertura.estaVigente(AHORA));
		assertTrue(cobertura.estaVigente(AHORA.plusHours(8).minusSeconds(1)));
		// Después ("hasta" es exclusivo): vence sola, sin ningún proceso
		assertFalse(cobertura.estaVigente(AHORA.plusHours(8)));
		assertFalse(cobertura.estaProgramada(AHORA.plusHours(8)));
		// Cancelada: ni vigente ni programada
		cobertura.cancelar(supervisor, AHORA.plusHours(1));
		assertFalse(cobertura.estaVigente(AHORA.plusHours(2)));
	}

	// --- Ayudas ---

	private AsignacionTemporalRequest request(OffsetDateTime desde, OffsetDateTime hasta, String motivo) {
		return new AsignacionTemporalRequest(ID_VIGILANTE, ID_CUBIERTA, desde, hasta, motivo);
	}

	private AsignacionTemporal asignacion(OffsetDateTime desde, OffsetDateTime hasta) {
		AsignacionTemporal asignacion = new AsignacionTemporal(vigilante, cubierta, desde, hasta, MOTIVO, supervisor);
		ReflectionTestUtils.setField(asignacion, "idAsignacionTemporal", 40L);
		return asignacion;
	}

	private AsignacionTemporal existente(OffsetDateTime desde, OffsetDateTime hasta) {
		AsignacionTemporal asignacion = asignacion(desde, hasta);
		when(asignacionTemporalDao.findParaCancelar(40L)).thenReturn(Optional.of(asignacion));
		return asignacion;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> detalleAuditado(AccionAuditoria accion) {
		ArgumentCaptor<Map<String, Object>> detalle = ArgumentCaptor.forClass(Map.class);
		verify(auditoriaService).registrar(eq(accion), detalle.capture(), isNull(), eq(supervisor));
		return detalle.getValue();
	}

	private void verificarQueNoSeGuardoNiAudito() {
		verify(asignacionTemporalDao, never()).save(any());
		verify(asignacionTemporalDao, never()).existsSolapada(anyLong(), any(), any());
		verifyNoInteractions(auditoriaService);
	}

	private static Zona zona(int id, String nombre) {
		Zona zona = new Zona();
		zona.setIdZona(id);
		zona.setNombreZona(nombre);
		zona.setEstadoActivo(true);
		return zona;
	}

	private static Usuario usuario(long id, String nombreRol, String nombres, String apellido, Zona zona) {
		Rol rol = new Rol();
		rol.setNombreRol(nombreRol);
		Usuario usuario = new Usuario();
		usuario.setIdUsuario(id);
		usuario.setNombres(nombres);
		usuario.setApellidoPaterno(apellido);
		usuario.setEstadoActivo(true);
		usuario.setRol(rol);
		usuario.setZona(zona);
		return usuario;
	}

}
