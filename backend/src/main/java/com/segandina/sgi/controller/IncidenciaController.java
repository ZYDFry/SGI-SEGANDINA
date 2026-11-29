package com.segandina.sgi.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.IncidenciaRequest;
import com.segandina.sgi.dto.request.PeriodoFiltro;
import com.segandina.sgi.dto.request.TransicionEstadoRequest;
import com.segandina.sgi.dto.response.IncidenciaDetalleResponse;
import com.segandina.sgi.dto.response.IncidenciaHistorialResponse;
import com.segandina.sgi.dto.response.IncidenciaResponse;
import com.segandina.sgi.dto.response.MiIncidenciaResponse;
import com.segandina.sgi.dto.response.PaginaResponse;
import com.segandina.sgi.service.IncidenciaService;

import jakarta.validation.Valid;

/**
 * Endpoints de incidencias: registro y corrección por el autor (RF-03) , historial (RF-04) y gestión del caso (RF-10).
 */
@RestController
@RequestMapping("/api/incidencias")
public class IncidenciaController {

	private final IncidenciaService incidenciaService;

	public IncidenciaController(IncidenciaService incidenciaService) {
		this.incidenciaService = incidenciaService;
	}

	/**
	 * Registra una incidencia a nombre del dueño del token. Roles: Vigilante y Administrador.
	 *
	 * @param request datos del formulario
	 * @param jwt     token ya validado por Spring Security; su {@code sub} es el id del usuario
	 * @return 201 con la incidencia guardada; 400 si los datos son inválidos o incumplen una regla; 401 sin
	 *         token válido o si el usuario está inactivo; 403 con otro rol
	 */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public IncidenciaResponse registrar(@Valid @RequestBody IncidenciaRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return incidenciaService.registrar(request, Long.valueOf(jwt.getSubject()));
	}

	/**
	 * Corrige una incidencia propia dentro del plazo de corrección (RF-03). Roles: Vigilante y Administrador.
	 *
	 * @param id      id de la incidencia
	 * @param request datos corregidos (mismo cuerpo que el registro; sin {@code fechaHora} se conserva la guardada)
	 * @param jwt     token ya validado; solo su dueño, si es el autor, puede corregirla
	 * @return 200 con la incidencia como quedó (también si no cambió nada); 400 si venció el plazo, si el Vigilante
	 *         cambia la zona o si los datos incumplen una regla; 401 sin token válido; 403 con rol Supervisor; 404 si
	 *         no existe o la registró otro usuario
	 */
	@PutMapping("/{id}")
	public IncidenciaResponse corregir(@PathVariable Long id, @Valid @RequestBody IncidenciaRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return incidenciaService.corregir(id, request, Long.valueOf(jwt.getSubject()));
	}

	/**
	 * Historial de incidencias, de la más reciente a la más antigua. Roles: Administrador y Supervisor.
	 * <p>
	 * Query params: {@code periodo} (HOY, ULTIMOS_7_DIAS, ULTIMOS_30_DIAS por defecto, MES_ACTUAL, ANIO_ACTUAL,
	 * PERSONALIZADO), {@code desde} y {@code hasta} (AAAA-MM-DD, solo con PERSONALIZADO), {@code idZona},
	 * {@code idNivelGravedad}, {@code idTipoEvento} y {@code estado} (estado de atención actual: REGISTRADA, EN_ATENCION,
	 * RESUELTA o CERRADA; otro valor responde 400).
	 *
	 * @param filtro filtros tomados de los query params
	 * @param page   página desde 0
	 * @param size   tamaño de página (1 a 100)
	 * @return 200 con la página; 400 si el periodo o las fechas no son válidos
	 */
	@GetMapping
	public PaginaResponse<IncidenciaHistorialResponse> buscar(IncidenciaFiltro filtro,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PaginaResponse.desde(incidenciaService.buscar(filtro, page, size));
	}

	/**
	 * "Mis incidencias": las que registró el dueño del token, de la más reciente a la más antigua. Roles: Vigilante
	 * y Administrador (el Supervisor recibe 403).
	 * <p>
	 * Query params: {@code periodo}, {@code desde} y {@code hasta}, con los mismos valores que el historial.
	 *
	 * @param filtro periodo o fechas tomados de los query params
	 * @param jwt    token ya validado; su {@code sub} es el id del usuario cuyas incidencias se listan
	 * @param page   página desde 0
	 * @param size   tamaño de página (1 a 100)
	 * @return 200 con la página; 400 si el periodo o las fechas no son válidos
	 */
	@GetMapping("/mias")
	public PaginaResponse<MiIncidenciaResponse> buscarPropias(PeriodoFiltro filtro, @AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PaginaResponse.desde(incidenciaService.buscarPropias(filtro, Long.valueOf(jwt.getSubject()), page, size));
	}

	/**
	 * Detalle del caso (RF-10): el hecho, el estado actual, las transiciones permitidas y el historial de estados.
	 * Roles: Administrador y Supervisor (cualquier incidencia) y Vigilante (solo las que registró).
	 *
	 * @param id  id de la incidencia
	 * @param jwt token ya validado; su {@code sub} es el id del usuario
	 * @return 200 con el detalle; 401 sin token válido; 404 si no existe o, para un Vigilante, es ajena
	 */
	@GetMapping("/{id}")
	public IncidenciaDetalleResponse obtenerDetalle(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return incidenciaService.obtenerDetalle(id, Long.valueOf(jwt.getSubject()));
	}

	/**
	 * Cambia el estado del caso (RF-10). Roles: Administrador y Supervisor.
	 *
	 * @param id      id de la incidencia
	 * @param request estado nuevo, comentario (10 a 1000 caracteres; al reabrir, el motivo) y resultado (solo al
	 *                resolver)
	 * @param jwt     token ya validado; su {@code sub} es quien hace el cambio
	 * @return 200 con el detalle actualizado; 400 si la transición no está permitida o el comentario o el resultado no
	 *         cumplen las reglas; 401 sin token válido; 403 con rol Vigilante; 404 si la incidencia no existe
	 */
	@PostMapping("/{id}/estados")
	public IncidenciaDetalleResponse cambiarEstado(@PathVariable Long id,
			@Valid @RequestBody TransicionEstadoRequest request, @AuthenticationPrincipal Jwt jwt) {
		return incidenciaService.cambiarEstado(id, request, Long.valueOf(jwt.getSubject()));
	}

}
