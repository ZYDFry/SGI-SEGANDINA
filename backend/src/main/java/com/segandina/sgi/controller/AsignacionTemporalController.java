package com.segandina.sgi.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.segandina.sgi.dto.request.AsignacionTemporalRequest;
import com.segandina.sgi.dto.response.AsignacionTemporalResponse;
import com.segandina.sgi.service.AsignacionTemporalService;

import jakarta.validation.Valid;

/**
 * Coberturas temporales de vigilantes en otra zona (RF-07), para el Administrador y el Supervisor (el Vigilante
 * recibe 403). No hay {@code DELETE}: una cobertura se cancela con {@code PATCH /{id}/cancelacion} y vence sola al
 * pasar {@code hasta}.
 */
@RestController
@RequestMapping("/api/asignaciones-temporales")
public class AsignacionTemporalController {

	private final AsignacionTemporalService asignacionTemporalService;

	public AsignacionTemporalController(AsignacionTemporalService asignacionTemporalService) {
		this.asignacionTemporalService = asignacionTemporalService;
	}

	/**
	 * Coberturas vigentes y programadas, ordenadas por inicio.
	 *
	 * @param idZona    solo las que cubren esa zona
	 * @param idUsuario solo las de ese vigilante
	 * @return 200 con la lista (sin DNI)
	 */
	@GetMapping
	public List<AsignacionTemporalResponse> listar(@RequestParam(required = false) Integer idZona,
			@RequestParam(required = false) Long idUsuario) {
		return asignacionTemporalService.listar(idZona, idUsuario);
	}

	/**
	 * Crea una cobertura temporal de un Vigilante activo en otra zona activa.
	 *
	 * @param request vigilante, zona, desde, hasta y motivo
	 * @param jwt     token del Administrador o Supervisor
	 * @return 201 con la cobertura; 400 si los datos o las fechas no son válidos o se cruza con otra; 404 si el
	 *         vigilante no existe
	 */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public AsignacionTemporalResponse crear(@Valid @RequestBody AsignacionTemporalRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		return asignacionTemporalService.crear(request, Long.valueOf(jwt.getSubject()));
	}

	/**
	 * Cancela antes de tiempo una cobertura vigente o programada.
	 *
	 * @param id  id de la cobertura
	 * @param jwt token del Administrador o Supervisor
	 * @return 200 con la cobertura cancelada; 400 si ya fue cancelada o ya venció; 404 si no existe
	 */
	@PatchMapping("/{id}/cancelacion")
	public AsignacionTemporalResponse cancelar(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return asignacionTemporalService.cancelar(id, Long.valueOf(jwt.getSubject()));
	}

}
