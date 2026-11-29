package com.segandina.sgi.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.test.util.ReflectionTestUtils;

import com.segandina.sgi.config.IncidenciaProperties;
import com.segandina.sgi.config.RelojConfig;
import com.segandina.sgi.dao.IncidenciaDao;
import com.segandina.sgi.dao.IncidenciaEstadoDao;
import com.segandina.sgi.dao.NivelGravedadDao;
import com.segandina.sgi.dao.TipoEventoDao;
import com.segandina.sgi.dao.UsuarioDao;
import com.segandina.sgi.dao.ZonaDao;
import com.segandina.sgi.dto.request.TransicionEstadoRequest;
import com.segandina.sgi.dto.response.IncidenciaDetalleResponse;
import com.segandina.sgi.exception.CredencialesInvalidasException;
import com.segandina.sgi.exception.ParametroInvalidoException;
import com.segandina.sgi.exception.RecursoNoEncontradoException;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.model.AccionAuditoria;
import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.Incidencia;
import com.segandina.sgi.model.IncidenciaEstado;
import com.segandina.sgi.model.NivelGravedad;
import com.segandina.sgi.model.ResultadoResolucion;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.TipoEvento;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;
import com.segandina.sgi.service.AsignacionTemporalService;
import com.segandina.sgi.service.AuditoriaService;
import com.segandina.sgi.service.IncidenciaService;
import com.segandina.sgi.service.UsuarioService;

/**
 * Pruebas unitarias de la gestión del caso (RF-10): transiciones, comentario, resultado, concurrencia, auditoría y
 * detalle, con DAO y auditoría simulados.
 */
class GestionCasoServiceImplTest {

	private static final long ID_INCIDENCIA = 100L;
	private static final long ID_SUPERVISOR = 2L;
	private static final long ID_VIGILANTE = 9L;
	private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-01T10:00:00-05:00");
	private static final String COMENTARIO = "Se envió al vigilante de ronda";

	/** Los pares permitidos, escritos igual que el CHECK chk_inc_estado_transicion de modelo_datos.sql. */
	private static final Set<String> PERMITIDAS = Set.of("REGISTRADA->EN_ATENCION", "EN_ATENCION->RESUELTA",
			"RESUELTA->CERRADA", "RESUELTA->EN_ATENCION", "CERRADA->EN_ATENCION");

	private IncidenciaDao incidenciaDao;
	private IncidenciaEstadoDao incidenciaEstadoDao;
	private UsuarioDao usuarioDao;
	private AuditoriaService auditoriaService;
	private IncidenciaServiceImpl servicio;
	private Usuario supervisor;
	private Usuario vigilante;
	private Incidencia incidencia;

	@BeforeEach
	void preparar() {
		incidenciaDao = mock(IncidenciaDao.class);
		incidenciaEstadoDao = mock(IncidenciaEstadoDao.class);
		usuarioDao = mock(UsuarioDao.class);
		auditoriaService = mock(AuditoriaService.class);
		Clock reloj = Clock.fixed(Instant.from(AHORA), RelojConfig.ZONA_LIMA);
		servicio = new IncidenciaServiceImpl(incidenciaDao, incidenciaEstadoDao, usuarioDao, mock(ZonaDao.class),
				mock(TipoEventoDao.class), mock(NivelGravedadDao.class), auditoriaService,
				mock(AsignacionTemporalService.class), reloj,
				new IncidenciaProperties(Duration.ofMinutes(15)));

		supervisor = usuario(ID_SUPERVISOR, "Supervisor", "Ana", "Torres");
		vigilante = usuario(ID_VIGILANTE, UsuarioService.ROL_VIGILANTE, "José", "Núñez");
		when(usuarioDao.findById(ID_SUPERVISOR)).thenReturn(Optional.of(supervisor));
		when(usuarioDao.findById(ID_VIGILANTE)).thenReturn(Optional.of(vigilante));

		incidencia = new Incidencia();
		incidencia.setIdIncidencia(ID_INCIDENCIA);
		incidencia.setFechaHora(AHORA.minusHours(3));
		incidencia.setDescripcion("Puerta lateral abierta");
		Zona zona = new Zona();
		zona.setIdZona(1);
		zona.setNombreZona("Sede Miraflores");
		incidencia.setZona(zona);
		TipoEvento tipo = new TipoEvento();
		tipo.setIdTipoEvento((short) 3);
		tipo.setNombreTipoEvento("Alerta");
		incidencia.setTipoEvento(tipo);
		NivelGravedad nivel = new NivelGravedad();
		nivel.setIdNivelGravedad((short) 2);
		nivel.setNombreNivel("Media");
		incidencia.setNivelGravedad(nivel);
		incidencia.setUsuario(vigilante);
		ReflectionTestUtils.setField(incidencia, "fechaRegistro", AHORA.minusHours(3));
		when(incidenciaDao.findParaGestion(ID_INCIDENCIA)).thenReturn(Optional.of(incidencia));
		when(incidenciaDao.findConRelacionesByIdIncidencia(ID_INCIDENCIA)).thenReturn(Optional.of(incidencia));
		when(incidenciaEstadoDao.save(any(IncidenciaEstado.class))).thenAnswer(inv -> inv.getArgument(0));
	}

	// --- Tabla completa de transiciones ---

	static Stream<Arguments> todasLasCombinaciones() {
		List<Arguments> combinaciones = new ArrayList<>();
		for (EstadoAtencion origen : EstadoAtencion.values()) {
			for (EstadoAtencion destino : EstadoAtencion.values()) {
				combinaciones.add(Arguments.of(origen, destino));
			}
		}
		return combinaciones.stream();
	}

	@ParameterizedTest(name = "{0} -> {1}")
	@MethodSource("todasLasCombinaciones")
	void cadaCombinacionSeAceptaSoloSiEstaEnElCheck(EstadoAtencion origen, EstadoAtencion destino) {
		enEstado(origen);
		ResultadoResolucion resultado = destino == EstadoAtencion.RESUELTA ? ResultadoResolucion.ATENDIDA : null;
		TransicionEstadoRequest request = new TransicionEstadoRequest(destino, COMENTARIO, resultado);

		if (PERMITIDAS.contains(origen + "->" + destino)) {
			IncidenciaDetalleResponse detalle = servicio.cambiarEstado(ID_INCIDENCIA, request, ID_SUPERVISOR);

			IncidenciaEstado guardado = capturarCambio();
			assertEquals(origen, guardado.getEstadoAnterior());
			assertEquals(destino, guardado.getEstadoNuevo());
			assertEquals(supervisor, guardado.getUsuario());
			assertEquals(destino.name(), detalle.estadoAtencion().codigo());
			assertEquals(destino.name(), detalle.incidencia().estadoAtencion().codigo());
		} else {
			ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
					() -> servicio.cambiarEstado(ID_INCIDENCIA, request, ID_SUPERVISOR));
			assertEquals(IncidenciaService.transicionNoPermitida(origen, destino), ex.getMessage());
			assertFalse(ex instanceof ParametroInvalidoException);
			verify(incidenciaEstadoDao, never()).save(any());
			verifyNoInteractions(auditoriaService);
		}
	}

	@Test
	void elMensajeDeTransicionNoPermitidaNombraLosDestinosValidos() {
		assertEquals("No se puede pasar de Registrada a Resuelta; desde Registrada solo se puede pasar a En atención",
				IncidenciaService.transicionNoPermitida(EstadoAtencion.REGISTRADA, EstadoAtencion.RESUELTA));
		assertEquals("No se puede pasar de Resuelta a Registrada; desde Resuelta solo se puede pasar a En atención o"
				+ " Cerrada", IncidenciaService.transicionNoPermitida(EstadoAtencion.RESUELTA,
						EstadoAtencion.REGISTRADA));
	}

	// --- Comentario obligatorio en todas las transiciones ---

	static Stream<Arguments> transicionesValidas() {
		return Stream.of(
				Arguments.of(EstadoAtencion.REGISTRADA, EstadoAtencion.EN_ATENCION, false),
				Arguments.of(EstadoAtencion.EN_ATENCION, EstadoAtencion.RESUELTA, false),
				Arguments.of(EstadoAtencion.RESUELTA, EstadoAtencion.CERRADA, false),
				Arguments.of(EstadoAtencion.RESUELTA, EstadoAtencion.EN_ATENCION, true),
				Arguments.of(EstadoAtencion.CERRADA, EstadoAtencion.EN_ATENCION, true));
	}

	@ParameterizedTest(name = "{0} -> {1}")
	@MethodSource("transicionesValidas")
	void comentarioDeMenosDeDiezCaracteresSeRechazaEnTodas(EstadoAtencion origen, EstadoAtencion destino,
			boolean reapertura) {
		enEstado(origen);
		ResultadoResolucion resultado = destino == EstadoAtencion.RESUELTA ? ResultadoResolucion.ATENDIDA : null;
		for (String comentario : new String[] { null, "", "          ", "123456789", "   12345678   " }) {
			ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
					() -> servicio.cambiarEstado(ID_INCIDENCIA, new TransicionEstadoRequest(destino, comentario,
							resultado), ID_SUPERVISOR));
			assertEquals("comentario", ex.getCampo());
			assertEquals(IncidenciaService.comentarioCorto(reapertura), ex.getMessage());
		}
		verify(incidenciaEstadoDao, never()).save(any());
		verifyNoInteractions(auditoriaService);
	}

	@Test
	void alReabrirElAvisoHablaDelMotivo() {
		assertEquals("el motivo de la reapertura debe tener al menos 10 caracteres",
				IncidenciaService.comentarioCorto(true));
		assertEquals("el comentario debe tener al menos 10 caracteres", IncidenciaService.comentarioCorto(false));
	}

	@Test
	void elComentarioSeGuardaSinEspaciosEnLosExtremosYDiezCaracteresBastan() {
		enEstado(EstadoAtencion.REGISTRADA);

		servicio.cambiarEstado(ID_INCIDENCIA,
				new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION, "   1234567890   ", null), ID_SUPERVISOR);

		assertEquals("1234567890", capturarCambio().getComentario());
	}

	@Test
	void reabrirGuardaElMotivoYVuelveAEnAtencion() {
		enEstado(EstadoAtencion.CERRADA);
		String motivo = "El cliente reporta que la puerta sigue abierta";

		IncidenciaDetalleResponse detalle = servicio.cambiarEstado(ID_INCIDENCIA,
				new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION, motivo, null), ID_SUPERVISOR);

		IncidenciaEstado guardado = capturarCambio();
		assertEquals(EstadoAtencion.CERRADA, guardado.getEstadoAnterior());
		assertEquals(motivo, guardado.getComentario());
		assertNull(guardado.getResultado());
		assertEquals("EN_ATENCION", detalle.estadoAtencion().codigo());
	}

	// --- Resultado solo al resolver ---

	@Test
	void resolverSinResultadoSeRechaza() {
		enEstado(EstadoAtencion.EN_ATENCION);

		ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
				() -> servicio.cambiarEstado(ID_INCIDENCIA,
						new TransicionEstadoRequest(EstadoAtencion.RESUELTA, COMENTARIO, null), ID_SUPERVISOR));

		assertEquals("resultado", ex.getCampo());
		assertEquals(IncidenciaService.RESULTADO_OBLIGATORIO, ex.getMessage());
		verify(incidenciaEstadoDao, never()).save(any());
	}

	@ParameterizedTest(name = "{0} -> {1}")
	@MethodSource("transicionesValidas")
	void resultadoEnUnaTransicionQueNoEsResolverSeRechaza(EstadoAtencion origen, EstadoAtencion destino) {
		if (destino == EstadoAtencion.RESUELTA) {
			return;
		}
		enEstado(origen);

		ParametroInvalidoException ex = assertThrows(ParametroInvalidoException.class,
				() -> servicio.cambiarEstado(ID_INCIDENCIA, new TransicionEstadoRequest(destino, COMENTARIO,
						ResultadoResolucion.FALSA_ALARMA), ID_SUPERVISOR));

		assertEquals("resultado", ex.getCampo());
		assertEquals(IncidenciaService.RESULTADO_SOLO_AL_RESOLVER, ex.getMessage());
		verify(incidenciaEstadoDao, never()).save(any());
	}

	@Test
	void resolverGuardaElResultadoYAuditaSinElComentario() {
		enEstado(EstadoAtencion.EN_ATENCION);

		servicio.cambiarEstado(ID_INCIDENCIA, new TransicionEstadoRequest(EstadoAtencion.RESUELTA, COMENTARIO,
				ResultadoResolucion.FALSA_ALARMA), ID_SUPERVISOR);

		assertEquals(ResultadoResolucion.FALSA_ALARMA, capturarCambio().getResultado());
		Map<String, Object> esperado = new LinkedHashMap<>();
		esperado.put("idIncidencia", ID_INCIDENCIA);
		esperado.put("estadoAnterior", "EN_ATENCION");
		esperado.put("estadoNuevo", "RESUELTA");
		esperado.put("resultado", "FALSA_ALARMA");
		verify(auditoriaService).registrar(AccionAuditoria.CAMBIAR_ESTADO_INCIDENCIA, esperado, null, supervisor);
	}

	@Test
	void sinResultadoLaAuditoriaLoGuardaComoNull() {
		enEstado(EstadoAtencion.REGISTRADA);

		servicio.cambiarEstado(ID_INCIDENCIA, new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION, COMENTARIO,
				null), ID_SUPERVISOR);

		@SuppressWarnings("unchecked")
		ArgumentCaptor<Map<String, Object>> detalle = ArgumentCaptor.forClass(Map.class);
		verify(auditoriaService).registrar(any(), detalle.capture(), any(), any());
		assertTrue(detalle.getValue().containsKey("resultado"));
		assertNull(detalle.getValue().get("resultado"));
		assertFalse(detalle.getValue().containsKey("comentario"));
	}

	// --- Concurrencia ---

	@Test
	void siOtroUsuarioYaAtendioElCasoLaMismaTransicionSeRechaza() {
		// Dos supervisores vieron el caso en REGISTRADA; el primero ya lo pasó a EN_ATENCION. Con la fila bloqueada,
		// el segundo lee el estado ya cambiado y su pedido deja de ser válido
		enEstado(EstadoAtencion.EN_ATENCION);

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
				() -> servicio.cambiarEstado(ID_INCIDENCIA, new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION,
						COMENTARIO, null), ID_SUPERVISOR));

		assertEquals(IncidenciaService.transicionNoPermitida(EstadoAtencion.EN_ATENCION, EstadoAtencion.EN_ATENCION),
				ex.getMessage());
		verify(incidenciaDao).findParaGestion(ID_INCIDENCIA);
		verify(incidenciaEstadoDao, never()).save(any());
	}

	@Test
	void siElTriggerDetectaUnEstadoAnteriorDesactualizadoSeResponde400SinAuditar() {
		enEstado(EstadoAtencion.REGISTRADA);
		when(incidenciaEstadoDao.save(any(IncidenciaEstado.class))).thenThrow(new JpaSystemException(
				new RuntimeException("El estado anterior REGISTRADA no coincide con el actual EN_ATENCION")));

		ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
				() -> servicio.cambiarEstado(ID_INCIDENCIA, new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION,
						COMENTARIO, null), ID_SUPERVISOR));

		assertEquals(IncidenciaService.ESTADO_CAMBIO_CONCURRENTE, ex.getMessage());
		verifyNoInteractions(auditoriaService);
	}

	@Test
	void unaViolacionDeUnCheckTambienSeRespondeComoRegla() {
		enEstado(EstadoAtencion.REGISTRADA);
		when(incidenciaEstadoDao.save(any(IncidenciaEstado.class)))
				.thenThrow(new DataIntegrityViolationException("chk_inc_estado_transicion"));

		assertThrows(ReglaNegocioException.class, () -> servicio.cambiarEstado(ID_INCIDENCIA,
				new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION, COMENTARIO, null), ID_SUPERVISOR));
		verifyNoInteractions(auditoriaService);
	}

	// --- Existencia y usuario ---

	@Test
	void incidenciaInexistenteResponde404() {
		when(incidenciaDao.findParaGestion(999L)).thenReturn(Optional.empty());

		RecursoNoEncontradoException ex = assertThrows(RecursoNoEncontradoException.class,
				() -> servicio.cambiarEstado(999L, new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION,
						COMENTARIO, null), ID_SUPERVISOR));

		assertEquals(IncidenciaService.INCIDENCIA_NO_EXISTE, ex.getMessage());
		verifyNoInteractions(incidenciaEstadoDao, auditoriaService);
	}

	@Test
	void usuarioInactivoRecibe401() {
		supervisor.setEstadoActivo(false);

		assertThrows(CredencialesInvalidasException.class, () -> servicio.cambiarEstado(ID_INCIDENCIA,
				new TransicionEstadoRequest(EstadoAtencion.EN_ATENCION, COMENTARIO, null), ID_SUPERVISOR));
		verifyNoInteractions(incidenciaEstadoDao, auditoriaService);
	}

	// --- Detalle ---

	@Test
	void elSupervisorVeElDetalleConLasAccionesYElHistorial() {
		enEstado(EstadoAtencion.RESUELTA);
		IncidenciaEstado inicial = new IncidenciaEstado(incidencia, null, EstadoAtencion.REGISTRADA, null, null,
				vigilante);
		IncidenciaEstado resolucion = new IncidenciaEstado(incidencia, EstadoAtencion.EN_ATENCION,
				EstadoAtencion.RESUELTA, ResultadoResolucion.DERIVADA, "Derivada a serenazgo", supervisor);
		when(incidenciaEstadoDao.findByIncidenciaIdIncidenciaOrderByFechaHoraAscIdIncidenciaEstadoAsc(ID_INCIDENCIA))
				.thenReturn(List.of(inicial, resolucion));

		IncidenciaDetalleResponse detalle = servicio.obtenerDetalle(ID_INCIDENCIA, ID_SUPERVISOR);

		assertEquals("Resuelta", detalle.estadoAtencion().nombre());
		assertEquals("Puerta lateral abierta", detalle.incidencia().descripcion());
		// Desde RESUELTA: reabrir (EN_ATENCION) y cerrar, en el orden del flujo
		assertEquals(List.of("EN_ATENCION", "CERRADA"),
				detalle.accionesPermitidas().stream().map(a -> a.estadoNuevo().codigo()).toList());
		assertTrue(detalle.accionesPermitidas().get(0).esReapertura());
		assertFalse(detalle.accionesPermitidas().get(1).esReapertura());
		assertFalse(detalle.accionesPermitidas().get(1).requiereResultado());
		assertEquals(2, detalle.historialEstados().size());
		IncidenciaDetalleResponse.CambioEstado primero = detalle.historialEstados().get(0);
		assertNull(primero.estadoAnterior());
		assertEquals("REGISTRADA", primero.estadoNuevo().codigo());
		IncidenciaDetalleResponse.CambioEstado segundo = detalle.historialEstados().get(1);
		assertEquals("EN_ATENCION", segundo.estadoAnterior().codigo());
		assertEquals("Derivada a serenazgo", segundo.comentario());
		assertEquals("DERIVADA", segundo.resultado().codigo());
		assertEquals("Ana Torres", segundo.usuario().nombreCompleto());
		assertEquals(ID_SUPERVISOR, segundo.usuario().idUsuario());
		verifyNoInteractions(auditoriaService);
	}

	@Test
	void resolverOfreceLosCuatroResultados() {
		enEstado(EstadoAtencion.EN_ATENCION);

		IncidenciaDetalleResponse detalle = servicio.obtenerDetalle(ID_INCIDENCIA, ID_SUPERVISOR);

		IncidenciaDetalleResponse.Accion resolver = detalle.accionesPermitidas().get(0);
		assertEquals("RESUELTA", resolver.estadoNuevo().codigo());
		assertTrue(resolver.requiereResultado());
		assertEquals(List.of("ATENDIDA", "FALSA_ALARMA", "DUPLICADA", "DERIVADA"),
				resolver.resultados().stream().map(IncidenciaDetalleResponse.ResultadoResponse::codigo).toList());
	}

	@Test
	void elVigilanteVeSuIncidenciaSinAcciones() {
		enEstado(EstadoAtencion.REGISTRADA);

		IncidenciaDetalleResponse detalle = servicio.obtenerDetalle(ID_INCIDENCIA, ID_VIGILANTE);

		assertEquals("REGISTRADA", detalle.estadoAtencion().codigo());
		assertTrue(detalle.accionesPermitidas().isEmpty());
	}

	@Test
	void elVigilanteNoVeUnaIncidenciaAjena() {
		incidencia.setUsuario(supervisor);

		RecursoNoEncontradoException ex = assertThrows(RecursoNoEncontradoException.class,
				() -> servicio.obtenerDetalle(ID_INCIDENCIA, ID_VIGILANTE));

		assertEquals(IncidenciaService.INCIDENCIA_NO_EXISTE, ex.getMessage());
	}

	@Test
	void detalleDeIncidenciaInexistenteResponde404() {
		when(incidenciaDao.findConRelacionesByIdIncidencia(999L)).thenReturn(Optional.empty());

		assertThrows(RecursoNoEncontradoException.class, () -> servicio.obtenerDetalle(999L, ID_SUPERVISOR));
	}

	private void enEstado(EstadoAtencion estado) {
		// estado_atencion lo mantiene un trigger de la BD: la entidad no tiene setter
		ReflectionTestUtils.setField(incidencia, "estadoAtencion", estado);
	}

	private IncidenciaEstado capturarCambio() {
		ArgumentCaptor<IncidenciaEstado> cambio = ArgumentCaptor.forClass(IncidenciaEstado.class);
		verify(incidenciaEstadoDao).save(cambio.capture());
		return cambio.getValue();
	}

	private static Usuario usuario(long id, String rol, String nombres, String apellido) {
		Usuario usuario = new Usuario();
		usuario.setIdUsuario(id);
		usuario.setEstadoActivo(true);
		usuario.setNombres(nombres);
		usuario.setApellidoPaterno(apellido);
		usuario.setDni("4567891" + (id % 10));
		Rol r = new Rol();
		r.setNombreRol(rol);
		usuario.setRol(r);
		return usuario;
	}

}
