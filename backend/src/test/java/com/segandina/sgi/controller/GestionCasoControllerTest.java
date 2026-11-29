package com.segandina.sgi.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.segandina.sgi.config.JwtProperties;
import com.segandina.sgi.config.SecurityConfig;
import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.TransicionEstadoRequest;
import com.segandina.sgi.dto.response.EstadoAtencionResponse;
import com.segandina.sgi.dto.response.IncidenciaDetalleResponse;
import com.segandina.sgi.dto.response.IncidenciaHistorialResponse;
import com.segandina.sgi.dto.response.NivelGravedadResponse;
import com.segandina.sgi.dto.response.TipoEventoResponse;
import com.segandina.sgi.dto.response.ZonaResponse;
import com.segandina.sgi.exception.ParametroInvalidoException;
import com.segandina.sgi.exception.RecursoNoEncontradoException;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.model.EstadoAtencion;
import com.segandina.sgi.model.ResultadoResolucion;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.service.IncidenciaService;
import com.segandina.sgi.service.impl.JwtTokenServiceImpl;

/**
 * Pruebas de la gestión del caso (RF-10) en la API: detalle ({@code GET /api/incidencias/{id}}), cambio de estado
 * ({@code POST /api/incidencias/{id}/estados}) y filtro {@code estado} del historial, con la seguridad real y el
 * servicio simulado (sin BD).
 */
@WebMvcTest(IncidenciaController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secreto=secreto-de-pruebas-con-mas-de-32-bytes!")
class GestionCasoControllerTest {

	private static final String RESOLVER = """
			{"estadoNuevo":"RESUELTA","comentario":"Se verificó la puerta y quedó cerrada","resultado":"ATENDIDA"}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private JwtProperties jwtProperties;

	@MockitoBean
	private IncidenciaService incidenciaService;

	// --- POST /api/incidencias/{id}/estados ---

	@Test
	void supervisorYAdministradorCambianElEstadoConElUsuarioDelToken() throws Exception {
		TransicionEstadoRequest esperado = new TransicionEstadoRequest(EstadoAtencion.RESUELTA,
				"Se verificó la puerta y quedó cerrada", ResultadoResolucion.ATENDIDA);
		when(incidenciaService.cambiarEstado(eq(10L), eq(esperado), any())).thenReturn(detalle(EstadoAtencion.RESUELTA));

		for (String[] rol : new String[][] { { "Supervisor", "3" }, { "Administrador", "1" } }) {
			mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer(rol[0],
					Long.valueOf(rol[1]))).contentType(MediaType.APPLICATION_JSON).content(RESOLVER))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.estadoAtencion.codigo").value("RESUELTA"))
					.andExpect(jsonPath("$.estadoAtencion.nombre").value("Resuelta"))
					.andExpect(jsonPath("$.incidencia.idIncidencia").value(10))
					.andExpect(jsonPath("$.historialEstados").isArray())
					.andExpect(jsonPath("$..contrasena").isEmpty());
		}
		verify(incidenciaService).cambiarEstado(eq(10L), eq(esperado), eq(3L));
		verify(incidenciaService).cambiarEstado(eq(10L), eq(esperado), eq(1L));
	}

	@Test
	void elVigilanteNoCambiaEstadosAunqueSeaElAutor() throws Exception {
		mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer("Vigilante", 7L))
				.contentType(MediaType.APPLICATION_JSON).content(RESOLVER))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.mensaje").value("No tiene permisos para esta operación"));
		verifyNoInteractions(incidenciaService);
	}

	@Test
	void sinTokenResponde401() throws Exception {
		mockMvc.perform(post("/api/incidencias/10/estados").contentType(MediaType.APPLICATION_JSON).content(RESOLVER))
				.andExpect(status().isUnauthorized());
		verifyNoInteractions(incidenciaService);
	}

	@Test
	void transicionNoPermitidaResponde400ConElMensaje() throws Exception {
		String mensaje = IncidenciaService.transicionNoPermitida(EstadoAtencion.REGISTRADA, EstadoAtencion.RESUELTA);
		when(incidenciaService.cambiarEstado(eq(10L), any(), eq(3L))).thenThrow(new ReglaNegocioException(mensaje));

		mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content(RESOLVER))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value(mensaje));
	}

	@Test
	void comentarioCortoDelServicioLlegaConElCampoEnDetalles() throws Exception {
		when(incidenciaService.cambiarEstado(eq(10L), any(), eq(3L))).thenThrow(new ParametroInvalidoException(
				"comentario", IncidenciaService.comentarioCorto(false)));

		mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"estadoNuevo\":\"EN_ATENCION\",\"comentario\":\"corto\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0]").value("comentario: el comentario debe tener al menos 10 caracteres"));
	}

	@Test
	void sinComentarioNiEstadoResponde400PorCampoSinLlamarAlServicio() throws Exception {
		mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content("{\"comentario\":\"   \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("Datos de entrada inválidos"))
				.andExpect(jsonPath("$.detalles.length()").value(2));
		verifyNoInteractions(incidenciaService);
	}

	@Test
	void comentarioDeMasDeMilCaracteresResponde400() throws Exception {
		String largo = "x".repeat(1001);

		mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"estadoNuevo\":\"EN_ATENCION\",\"comentario\":\"" + largo + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0]").value("comentario: no debe superar los 1000 caracteres"));
		verifyNoInteractions(incidenciaService);
	}

	@Test
	void estadoOResultadoDesconocidoResponde400() throws Exception {
		for (String cuerpo : new String[] {
				"{\"estadoNuevo\":\"EN_REVISION\",\"comentario\":\"Comentario de prueba\"}",
				"{\"estadoNuevo\":\"RESUELTA\",\"comentario\":\"Comentario de prueba\",\"resultado\":\"OTRO\"}" }) {
			mockMvc.perform(post("/api/incidencias/10/estados").header("Authorization", bearer("Supervisor", 3L))
					.contentType(MediaType.APPLICATION_JSON).content(cuerpo))
					.andExpect(status().isBadRequest());
		}
		verifyNoInteractions(incidenciaService);
	}

	@Test
	void incidenciaInexistenteResponde404() throws Exception {
		when(incidenciaService.cambiarEstado(eq(99L), any(), eq(3L)))
				.thenThrow(new RecursoNoEncontradoException(IncidenciaService.INCIDENCIA_NO_EXISTE));

		mockMvc.perform(post("/api/incidencias/99/estados").header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content(RESOLVER))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.mensaje").value("La incidencia no existe"));
	}

	// --- GET /api/incidencias/{id} ---

	@Test
	void losTresRolesPidenElDetalleConSuUsuario() throws Exception {
		when(incidenciaService.obtenerDetalle(eq(10L), any())).thenReturn(detalle(EstadoAtencion.EN_ATENCION));

		for (String rol : new String[] { "Administrador", "Supervisor", "Vigilante" }) {
			mockMvc.perform(get("/api/incidencias/10").header("Authorization", bearer(rol, 5L)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.estadoAtencion.codigo").value("EN_ATENCION"))
					.andExpect(jsonPath("$.accionesPermitidas").isArray());
		}
		verify(incidenciaService, times(3)).obtenerDetalle(10L, 5L);
	}

	@Test
	void detalleAjenoParaElVigilanteResponde404() throws Exception {
		when(incidenciaService.obtenerDetalle(10L, 7L))
				.thenThrow(new RecursoNoEncontradoException(IncidenciaService.INCIDENCIA_NO_EXISTE));

		mockMvc.perform(get("/api/incidencias/10").header("Authorization", bearer("Vigilante", 7L)))
				.andExpect(status().isNotFound());
	}

	@Test
	void misIncidenciasSigueAntesQueElDetalle() throws Exception {
		when(incidenciaService.buscarPropias(any(), eq(7L), eq(0), eq(20)))
				.thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

		mockMvc.perform(get("/api/incidencias/mias").header("Authorization", bearer("Vigilante", 7L)))
				.andExpect(status().isOk());
		// El Supervisor sigue sin "Mis incidencias" (no cae en la regla del detalle)
		mockMvc.perform(get("/api/incidencias/mias").header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isForbidden());
		verify(incidenciaService).buscarPropias(any(), eq(7L), eq(0), eq(20));
	}

	@Test
	void elVigilanteSigueSinVerElHistorialCompleto() throws Exception {
		mockMvc.perform(get("/api/incidencias").header("Authorization", bearer("Vigilante", 7L)))
				.andExpect(status().isForbidden());
		verifyNoInteractions(incidenciaService);
	}

	// --- Filtro estado del historial ---

	@Test
	void elHistorialRecibeElFiltroDeEstado() throws Exception {
		IncidenciaFiltro filtro = new IncidenciaFiltro(null, null, null, null, null, null, EstadoAtencion.EN_ATENCION);
		when(incidenciaService.buscar(filtro, 0, 20)).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

		mockMvc.perform(get("/api/incidencias").param("estado", "EN_ATENCION")
				.header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isOk());
		verify(incidenciaService).buscar(filtro, 0, 20);
	}

	@Test
	void estadoNoValidoEnElHistorialResponde400() throws Exception {
		mockMvc.perform(get("/api/incidencias").param("estado", "REABIERTA")
				.header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0]").value("estado: valor no válido 'REABIERTA'"));
		verifyNoInteractions(incidenciaService);
	}

	private static IncidenciaDetalleResponse detalle(EstadoAtencion estado) {
		IncidenciaHistorialResponse hecho = new IncidenciaHistorialResponse(10L,
				OffsetDateTime.parse("2026-12-01T09:00:00-05:00"), OffsetDateTime.parse("2026-12-01T09:05:00-05:00"),
				"Puerta lateral abierta", new ZonaResponse(1, "Sede Miraflores", null, null, null, null, null, true),
				new TipoEventoResponse((short) 3, "Alerta", true),
				new NivelGravedadResponse((short) 2, "Media", (short) 2, true),
				new IncidenciaHistorialResponse.Registrador(7L, "12345678", "José Núñez"),
				EstadoAtencionResponse.desde(estado));
		return new IncidenciaDetalleResponse(hecho, EstadoAtencionResponse.desde(estado), List.of(), List.of());
	}

	private String bearer(String nombreRol, Long idUsuario) {
		Rol rol = new Rol();
		rol.setNombreRol(nombreRol);
		Usuario usuario = new Usuario();
		usuario.setIdUsuario(idUsuario);
		usuario.setDni("12345678");
		usuario.setRol(rol);
		return "Bearer " + new JwtTokenServiceImpl(jwtEncoder, jwtProperties).generarToken(usuario).token();
	}

}
