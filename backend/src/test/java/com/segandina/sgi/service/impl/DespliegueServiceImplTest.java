package com.segandina.sgi.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import com.segandina.sgi.dao.RolDao;
import com.segandina.sgi.dao.UsuarioDao;
import com.segandina.sgi.dao.ZonaDao;
import com.segandina.sgi.dto.response.VigilanteZonaResponse;
import com.segandina.sgi.dto.response.CoberturaResponse;
import com.segandina.sgi.exception.RecursoNoEncontradoException;
import com.segandina.sgi.model.Rol;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;
import com.segandina.sgi.service.AsignacionTemporalService;

/**
 * Pruebas de las consultas de la pantalla de despliegue de una zona (RF-07) con DAO simulados.
 */
class DespliegueServiceImplTest {

	private ZonaDao zonaDao;
	private UsuarioDao usuarioDao;
	private RolDao rolDao;
	private AsignacionTemporalService asignacionTemporalService;
	private DespliegueServiceImpl despliegueService;

	@BeforeEach
	void preparar() {
		zonaDao = mock(ZonaDao.class);
		usuarioDao = mock(UsuarioDao.class);
		rolDao = mock(RolDao.class);
		asignacionTemporalService = mock(AsignacionTemporalService.class);
		despliegueService = new DespliegueServiceImpl(zonaDao, usuarioDao, rolDao, asignacionTemporalService);
	}

	@Test
	void obtieneUnaZonaInactiva() {
		Zona zona = new Zona();
		zona.setIdZona(3);
		zona.setNombreZona("Zona Antigua");
		zona.setEstadoActivo(false);
		when(zonaDao.findById(3)).thenReturn(Optional.of(zona));

		assertEquals(false, despliegueService.obtenerZona(3).estadoActivo());
	}

	@Test
	void zonaInexistenteDevuelveNoEncontrado() {
		when(zonaDao.findById(99)).thenReturn(Optional.empty());

		assertThrows(RecursoNoEncontradoException.class, () -> despliegueService.obtenerZona(99));
	}

	@Test
	@SuppressWarnings("unchecked")
	void listaVigilantesConSuZonaYEstado() {
		Rol vigilante = new Rol();
		vigilante.setIdRol((short) 3);
		vigilante.setNombreRol("Vigilante");
		when(rolDao.findByNombreRol("Vigilante")).thenReturn(Optional.of(vigilante));
		Zona zona = new Zona();
		zona.setIdZona(1);
		zona.setNombreZona("Sede Miraflores");
		Usuario luis = new Usuario();
		luis.setIdUsuario(50L);
		luis.setDni("33333333");
		luis.setNombres("Luis");
		luis.setApellidoPaterno("Rojas");
		luis.setRol(vigilante);
		luis.setZona(zona);
		luis.setEstadoActivo(false);
		when(usuarioDao.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(luis));

		assertEquals(List.of(new VigilanteZonaResponse(50L, "Luis", "Rojas", null, 1, "Sede Miraflores", false, null)),
				despliegueService.listarVigilantes(1, null));
	}

	// CP-152: el vigilante de la zona base que cubre otra zona se lista con su cobertura (una sola consulta)
	@Test
	@SuppressWarnings("unchecked")
	void listaVigilantesConSuCoberturaVigente() {
		Rol vigilante = new Rol();
		vigilante.setIdRol((short) 3);
		vigilante.setNombreRol("Vigilante");
		when(rolDao.findByNombreRol("Vigilante")).thenReturn(Optional.of(vigilante));
		Zona zona = new Zona();
		zona.setIdZona(1);
		zona.setNombreZona("Sede Miraflores");
		Usuario luis = vigilante(50L, "Luis", "Rojas", vigilante, zona);
		Usuario ana = vigilante(51L, "Ana", "Soto", vigilante, zona);
		when(usuarioDao.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(luis, ana));
		CoberturaResponse cobertura = new CoberturaResponse(9L, 4, "Almacén Callao",
				OffsetDateTime.parse("2026-10-25T07:00:00-05:00"));
		when(asignacionTemporalService.coberturasVigentes(List.of(50L, 51L))).thenReturn(Map.of(50L, cobertura));

		List<VigilanteZonaResponse> lista = despliegueService.listarVigilantes(1, true);

		assertEquals(cobertura, lista.get(0).cobertura());
		// La zona base no cambia
		assertEquals(1, lista.get(0).idZona());
		assertNull(lista.get(1).cobertura());
	}

	private static Usuario vigilante(Long id, String nombres, String apellido, Rol rol, Zona zona) {
		Usuario usuario = new Usuario();
		usuario.setIdUsuario(id);
		usuario.setNombres(nombres);
		usuario.setApellidoPaterno(apellido);
		usuario.setRol(rol);
		usuario.setZona(zona);
		return usuario;
	}

	@Test
	void sinRolVigilanteDevuelveListaVacia() {
		when(rolDao.findByNombreRol("Vigilante")).thenReturn(Optional.empty());

		assertEquals(List.of(), despliegueService.listarVigilantes(null, true));
		verifyNoInteractions(usuarioDao);
	}

}
