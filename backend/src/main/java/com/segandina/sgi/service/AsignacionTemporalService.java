package com.segandina.sgi.service;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.segandina.sgi.dto.request.AsignacionTemporalRequest;
import com.segandina.sgi.dto.response.AsignacionTemporalResponse;
import com.segandina.sgi.dto.response.CoberturaResponse;
import com.segandina.sgi.model.AsignacionTemporal;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;

/**
 * Coberturas temporales de vigilantes en otra zona (RF-02 y RF-07), para el Administrador y el Supervisor, y zona
 * efectiva de un Vigilante: la de su cobertura vigente o, si no tiene, su zona base. La zona base
 * ({@code usuario.id_zona}) nunca cambia aquí y la cobertura vence sola al pasar {@code hasta}.
 */
public interface AsignacionTemporalService {

	/** Duración máxima de una cobertura; para más tiempo corresponde reasignar la zona base. */
	Duration DURACION_MAXIMA = Duration.ofDays(31);

	/** Desfase de reloj aceptado para {@code desde} (el mismo que en el registro de incidencias). */
	Duration TOLERANCIA_RELOJ = IncidenciaService.TOLERANCIA_RELOJ;

	/** Largo mínimo del motivo, sin los espacios de los extremos. */
	int MIN_MOTIVO = 10;

	String SOLO_VIGILANTES = "Solo se puede asignar temporalmente a un " + UsuarioService.ROL_VIGILANTE;
	String VIGILANTE_INACTIVO = "El " + UsuarioService.ROL_VIGILANTE + " está inactivo";
	String ZONA_INVALIDA = "La zona seleccionada no existe o está inactiva";
	String ZONA_IGUAL_A_LA_BASE = "debe ser distinta de la zona base del " + UsuarioService.ROL_VIGILANTE;
	String DESDE_EN_EL_PASADO = "no puede estar en el pasado";
	String HASTA_NO_POSTERIOR = "debe ser posterior al inicio";
	String DURACION_EXCEDIDA = "la cobertura no puede durar más de " + DURACION_MAXIMA.toDays() + " días";
	String MOTIVO_CORTO = "debe tener al menos " + MIN_MOTIVO + " caracteres";
	String SOLAPADA = "El " + UsuarioService.ROL_VIGILANTE + " ya tiene una cobertura que se cruza con esas fechas";
	String NO_EXISTE = "La asignación temporal no existe";
	String YA_CANCELADA = "La asignación temporal ya fue cancelada";
	String YA_VENCIDA = "La asignación temporal ya venció";

	/**
	 * Zona en la que está un Vigilante en un momento dado.
	 *
	 * @param zona      zona efectiva (la cubierta o la base); {@code null} si no tiene base ni cobertura
	 * @param cobertura cobertura vigente; {@code null} si está en su zona base
	 */
	record ZonaEfectiva(Zona zona, AsignacionTemporal cobertura) {

		/**
		 * Indica si el Vigilante está cubriendo otra zona.
		 *
		 * @return {@code true} si hay una cobertura vigente
		 */
		public boolean enCobertura() {
			return cobertura != null;
		}

	}

	/**
	 * Crea una cobertura temporal y la registra en auditoría ({@code ASIGNAR_TEMPORAL}).
	 *
	 * @param request vigilante, zona, vigencia y motivo
	 * @param idActor usuario del token (Administrador o Supervisor)
	 * @return la cobertura creada
	 * @throws com.segandina.sgi.exception.RecursoNoEncontradoException si el vigilante no existe
	 * @throws com.segandina.sgi.exception.ReglaNegocioException        si no es Vigilante, está inactivo, la zona no
	 *                                                                  es válida o es su base, las fechas no cumplen
	 *                                                                  las reglas o se cruza con otra cobertura
	 */
	AsignacionTemporalResponse crear(AsignacionTemporalRequest request, Long idActor);

	/**
	 * Cancela una cobertura vigente o programada y lo registra en auditoría ({@code CANCELAR_ASIGNACION_TEMPORAL}).
	 * Desde ese momento el Vigilante vuelve a su zona base; no se borra nada.
	 *
	 * @param idAsignacion id de la cobertura
	 * @param idActor      usuario del token (Administrador o Supervisor)
	 * @return la cobertura cancelada
	 * @throws com.segandina.sgi.exception.RecursoNoEncontradoException si no existe
	 * @throws com.segandina.sgi.exception.ReglaNegocioException        si ya fue cancelada o ya venció
	 */
	AsignacionTemporalResponse cancelar(Long idAsignacion, Long idActor);

	/**
	 * Lista las coberturas vigentes y programadas (no canceladas y sin vencer), ordenadas por inicio.
	 *
	 * @param idZona    solo las que cubren esa zona; {@code null}, de todas
	 * @param idUsuario solo las de ese vigilante; {@code null}, de todos
	 * @return las coberturas
	 */
	List<AsignacionTemporalResponse> listar(Integer idZona, Long idUsuario);

	/**
	 * Zona efectiva de un Vigilante ahora: la de su cobertura vigente con zona activa o, si no tiene, su zona base.
	 *
	 * @param vigilante usuario (con su zona base cargable)
	 * @return la zona efectiva y la cobertura que la explica, si hay
	 */
	ZonaEfectiva zonaEfectiva(Usuario vigilante);

	/**
	 * Cobertura vigente de un usuario ahora, para mostrarla.
	 *
	 * @param idUsuario id del usuario
	 * @return la cobertura, o vacío si está en su zona base
	 */
	Optional<CoberturaResponse> coberturaVigente(Long idUsuario);

	/**
	 * Coberturas vigentes de varios usuarios a la vez (una sola consulta).
	 *
	 * @param idsUsuario ids de los usuarios
	 * @return por id de usuario, su cobertura vigente; los que no cubren otra zona no aparecen
	 */
	Map<Long, CoberturaResponse> coberturasVigentes(Collection<Long> idsUsuario);

}
