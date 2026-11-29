package com.segandina.sgi.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.segandina.sgi.config.JwtProperties;
import com.segandina.sgi.config.SecurityConfig;
import com.segandina.sgi.dto.request.AsignacionTemporalRequest;
import com.segandina.sgi.dto.response.AsignacionTemporalResponse;
import com.segandina.sgi.exception.ParametroInvalidoException;
import com.segandina.sgi.exception.RecursoNoEncontradoException;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.service.AsignacionTemporalService;
import com.segandina.sgi.service.impl.JwtTokenServiceImpl;

/**
 * Pruebas de las coberturas temporales en la API ({@code /api/asignaciones-temporales}, RF-07, CP-148 y CP-149) con
 * la seguridad real y el servicio simulado (sin BD).
 */
@WebMvcTest(AsignacionTemporalController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secreto=secreto-de-pruebas-con-mas-de-32-bytes!")
class AsignacionTemporalControllerTest {

	private static final String URL = "/api/asignaciones-temporales";
	private static final String CUERPO = """
			{"idUsuario":7,"idZona":2,"desde":"2026-11-30T07:00:00-05:00","hasta":"2026-12-02T07:00:00-05:00",
			 "motivo":"Reemplazo por descanso médico"}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private JwtProperties jwtProperties;

	@MockitoBean
	private AsignacionTemporalService asignacionTemporalService;

	// CP-148: Administrador y Supervisor crean; el autor sale del token
	@Test
	void administradorYSupervisorCreanConElUsuarioDelToken() throws Exception {
		// Jackson puede normalizar el offset: se compara el instante, no el texto
		ArgumentMatcher<AsignacionTemporalRequest> esperado = r -> r.idUsuario() == 7L && r.idZona() == 2
				&& r.desde().isEqual(OffsetDateTime.parse("2026-11-30T07:00:00-05:00"))
				&& r.hasta().isEqual(OffsetDateTime.parse("2026-12-02T07:00:00-05:00"))
				&& "Reemplazo por descanso médico".equals(r.motivo());
		when(asignacionTemporalService.crear(argThat(esperado), any())).thenReturn(respuesta());

		for (String[] rol : new String[][] { { "Supervisor", "3" }, { "Administrador", "1" } }) {
			mockMvc.perform(post(URL).header("Authorization", bearer(rol[0], Long.valueOf(rol[1])))
					.contentType(MediaType.APPLICATION_JSON).content(CUERPO))
					.andExpect(status().isCreated())
					.andExpect(jsonPath("$.idAsignacion").value(40))
					.andExpect(jsonPath("$.estado").value("PROGRAMADA"))
					.andExpect(jsonPath("$.idZonaBase").value(1))
					.andExpect(jsonPath("$.idZona").value(2))
					.andExpect(jsonPath("$..dni").isEmpty())
					.andExpect(jsonPath("$..contrasena").isEmpty());
		}
		verify(asignacionTemporalService).crear(argThat(esperado), eq(3L));
		verify(asignacionTemporalService).crear(argThat(esperado), eq(1L));
	}

	// CP-148: el Vigilante no gestiona coberturas
	@Test
	void vigilanteRecibe403EnTodasLasOperaciones() throws Exception {
		String token = bearer("Vigilante", 7L);
		mockMvc.perform(post(URL).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));
		mockMvc.perform(patch(URL + "/40/cancelacion").header("Authorization", token))
				.andExpect(status().isForbidden());
		mockMvc.perform(get(URL).header("Authorization", token))
				.andExpect(status().isForbidden());
		verifyNoInteractions(asignacionTemporalService);
	}

	@Test
	void sinTokenResponde401() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
		verifyNoInteractions(asignacionTemporalService);
	}

	// CP-149: los campos obligatorios se validan antes del servicio
	@Test
	void camposFaltantesResponden400ConDetalle() throws Exception {
		mockMvc.perform(post(URL).header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content("{\"idUsuario\":7,\"motivo\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles").isArray())
				.andExpect(jsonPath("$.detalles.length()").value(4));
		verifyNoInteractions(asignacionTemporalService);
	}

	// CP-149: las reglas del servicio responden 400 con el campo
	@Test
	void reglaDeFechasResponde400ConElCampo() throws Exception {
		when(asignacionTemporalService.crear(any(), eq(3L)))
				.thenThrow(new ParametroInvalidoException("hasta", AsignacionTemporalService.HASTA_NO_POSTERIOR));

		mockMvc.perform(post(URL).header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detalles[0]").value("hasta: " + AsignacionTemporalService.HASTA_NO_POSTERIOR));
	}

	@Test
	void solapamientoResponde400() throws Exception {
		when(asignacionTemporalService.crear(any(), eq(3L)))
				.thenThrow(new ReglaNegocioException(AsignacionTemporalService.SOLAPADA));

		mockMvc.perform(post(URL).header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value(AsignacionTemporalService.SOLAPADA));
	}

	@Test
	void vigilanteInexistenteResponde404() throws Exception {
		when(asignacionTemporalService.crear(any(), eq(3L)))
				.thenThrow(new RecursoNoEncontradoException("El usuario no existe"));

		mockMvc.perform(post(URL).header("Authorization", bearer("Supervisor", 3L))
				.contentType(MediaType.APPLICATION_JSON).content(CUERPO))
				.andExpect(status().isNotFound());
	}

	@Test
	void cancelaConElUsuarioDelToken() throws Exception {
		when(asignacionTemporalService.cancelar(40L, 3L)).thenReturn(respuesta());

		mockMvc.perform(patch(URL + "/40/cancelacion").header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.idAsignacion").value(40));
		verify(asignacionTemporalService).cancelar(40L, 3L);
	}

	@Test
	void cancelarInexistenteResponde404YCanceladaResponde400() throws Exception {
		when(asignacionTemporalService.cancelar(99L, 3L))
				.thenThrow(new RecursoNoEncontradoException(AsignacionTemporalService.NO_EXISTE));
		when(asignacionTemporalService.cancelar(41L, 3L))
				.thenThrow(new ReglaNegocioException(AsignacionTemporalService.YA_CANCELADA));

		mockMvc.perform(patch(URL + "/99/cancelacion").header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.mensaje").value(AsignacionTemporalService.NO_EXISTE));
		mockMvc.perform(patch(URL + "/41/cancelacion").header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value(AsignacionTemporalService.YA_CANCELADA));
	}

	@Test
	void noHayDeleteDeCoberturas() throws Exception {
		mockMvc.perform(delete(URL + "/40")
				.header("Authorization", bearer("Administrador", 1L)))
				.andExpect(result -> {
					int codigo = result.getResponse().getStatus();
					if (codigo < 400) {
						throw new AssertionError("DELETE no debe existir, respondió " + codigo);
					}
				});
		verifyNoInteractions(asignacionTemporalService);
	}

	@Test
	void listaPorZonaYPorVigilante() throws Exception {
		when(asignacionTemporalService.listar(2, null)).thenReturn(List.of(respuesta()));
		when(asignacionTemporalService.listar(null, 7L)).thenReturn(List.of());

		mockMvc.perform(get(URL).param("idZona", "2").header("Authorization", bearer("Supervisor", 3L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].nombreZona").value("Almacén Callao"))
				.andExpect(jsonPath("$[0].nombreZonaBase").value("Sede Miraflores"));
		mockMvc.perform(get(URL).param("idUsuario", "7").header("Authorization", bearer("Administrador", 1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
	}

	private static AsignacionTemporalResponse respuesta() {
		return new AsignacionTemporalResponse(40L, 7L, "Luis Rojas", 1, "Sede Miraflores", 2, "Almacén Callao",
				OffsetDateTime.parse("2026-11-30T07:00:00-05:00"), OffsetDateTime.parse("2026-12-02T07:00:00-05:00"),
				"Reemplazo por descanso médico", AsignacionTemporalResponse.Estado.PROGRAMADA, "Ana Torres",
				OffsetDateTime.parse("2026-11-29T10:00:00-05:00"), null);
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
