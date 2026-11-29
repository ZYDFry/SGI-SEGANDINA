package com.segandina.sgi.service.impl;

import static com.segandina.sgi.service.impl.SoporteServicio.actor;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.segandina.sgi.dao.AsignacionTemporalDao;
import com.segandina.sgi.dao.UsuarioDao;
import com.segandina.sgi.dao.ZonaDao;
import com.segandina.sgi.dto.request.AsignacionTemporalRequest;
import com.segandina.sgi.dto.response.AsignacionTemporalResponse;
import com.segandina.sgi.dto.response.CoberturaResponse;
import com.segandina.sgi.exception.ParametroInvalidoException;
import com.segandina.sgi.exception.RecursoNoEncontradoException;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.model.AccionAuditoria;
import com.segandina.sgi.model.AsignacionTemporal;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.model.Zona;
import com.segandina.sgi.service.AsignacionTemporalService;
import com.segandina.sgi.service.AuditoriaService;
import com.segandina.sgi.service.UsuarioService;

@Service
public class AsignacionTemporalServiceImpl implements AsignacionTemporalService {

	private final AsignacionTemporalDao asignacionTemporalDao;
	private final UsuarioDao usuarioDao;
	private final ZonaDao zonaDao;
	private final AuditoriaService auditoriaService;
	private final Clock reloj;

	public AsignacionTemporalServiceImpl(AsignacionTemporalDao asignacionTemporalDao, UsuarioDao usuarioDao,
			ZonaDao zonaDao, AuditoriaService auditoriaService, Clock reloj) {
		this.asignacionTemporalDao = asignacionTemporalDao;
		this.usuarioDao = usuarioDao;
		this.zonaDao = zonaDao;
		this.auditoriaService = auditoriaService;
		this.reloj = reloj;
	}

	@Override
	@Transactional
	public AsignacionTemporalResponse crear(AsignacionTemporalRequest request, Long idActor) {
		Usuario autor = actor(usuarioDao, idActor);
		Usuario vigilante = usuarioDao.findById(request.idUsuario())
				.orElseThrow(() -> new RecursoNoEncontradoException("El usuario no existe"));
		if (!UsuarioService.ROL_VIGILANTE.equals(vigilante.getRol().getNombreRol())) {
			throw new ReglaNegocioException(SOLO_VIGILANTES);
		}
		if (!Boolean.TRUE.equals(vigilante.getEstadoActivo())) {
			throw new ReglaNegocioException(VIGILANTE_INACTIVO);
		}
		Zona base = vigilante.getZona();
		if (base != null && base.getIdZona().equals(request.idZona())) {
			throw new ParametroInvalidoException("idZona", ZONA_IGUAL_A_LA_BASE);
		}
		Zona zona = zonaDao.findById(request.idZona())
				.filter(z -> Boolean.TRUE.equals(z.getEstadoActivo()))
				.orElseThrow(() -> new ReglaNegocioException(ZONA_INVALIDA));

		OffsetDateTime ahora = OffsetDateTime.now(reloj);
		OffsetDateTime desde = request.desde();
		OffsetDateTime hasta = request.hasta();
		if (desde.isBefore(ahora.minus(TOLERANCIA_RELOJ))) {
			throw new ParametroInvalidoException("desde", DESDE_EN_EL_PASADO);
		}
		if (!hasta.isAfter(desde)) {
			throw new ParametroInvalidoException("hasta", HASTA_NO_POSTERIOR);
		}
		if (hasta.isAfter(desde.plus(DURACION_MAXIMA))) {
			throw new ParametroInvalidoException("hasta", DURACION_EXCEDIDA);
		}
		String motivo = request.motivo().trim();
		if (motivo.length() < MIN_MOTIVO) {
			throw new ParametroInvalidoException("motivo", MOTIVO_CORTO);
		}
		if (asignacionTemporalDao.existsSolapada(vigilante.getIdUsuario(), desde, hasta)) {
			throw new ReglaNegocioException(SOLAPADA);
		}

		AsignacionTemporal guardada;
		try {
			// La restricción EXCLUDE de la BD cubre dos creaciones simultáneas para el mismo vigilante
			guardada = asignacionTemporalDao.save(new AsignacionTemporal(vigilante, zona, desde, hasta, motivo, autor));
		} catch (DataIntegrityViolationException ex) {
			throw new ReglaNegocioException(SOLAPADA);
		}

		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("idAsignacion", guardada.getIdAsignacionTemporal());
		detalle.put("idUsuario", vigilante.getIdUsuario());
		detalle.put("zonaBase", zonaAuditoria(base));
		detalle.put("zonaCubierta", zonaAuditoria(zona));
		detalle.put("desde", iso(desde));
		detalle.put("hasta", iso(hasta));
		detalle.put("motivo", motivo);
		auditoriaService.registrar(AccionAuditoria.ASIGNAR_TEMPORAL, detalle, null, autor);
		return AsignacionTemporalResponse.desde(guardada, ahora);
	}

	@Override
	@Transactional
	public AsignacionTemporalResponse cancelar(Long idAsignacion, Long idActor) {
		Usuario autor = actor(usuarioDao, idActor);
		// Con la fila bloqueada, para que dos cancelaciones simultáneas no se crucen
		AsignacionTemporal asignacion = asignacionTemporalDao.findParaCancelar(idAsignacion)
				.orElseThrow(() -> new RecursoNoEncontradoException(NO_EXISTE));
		OffsetDateTime ahora = OffsetDateTime.now(reloj);
		if (asignacion.getFechaCancelacion() != null) {
			throw new ReglaNegocioException(YA_CANCELADA);
		}
		if (!asignacion.estaVigente(ahora) && !asignacion.estaProgramada(ahora)) {
			throw new ReglaNegocioException(YA_VENCIDA);
		}

		asignacion.cancelar(autor, ahora);
		AsignacionTemporal guardada = asignacionTemporalDao.save(asignacion);

		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("idAsignacion", idAsignacion);
		detalle.put("idUsuario", asignacion.getUsuario().getIdUsuario());
		detalle.put("zonaCubierta", zonaAuditoria(asignacion.getZona()));
		detalle.put("desde", iso(asignacion.getDesde()));
		detalle.put("hastaOriginal", iso(asignacion.getHasta()));
		detalle.put("fechaCancelacion", iso(ahora));
		auditoriaService.registrar(AccionAuditoria.CANCELAR_ASIGNACION_TEMPORAL, detalle, null, autor);
		return AsignacionTemporalResponse.desde(guardada, ahora);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AsignacionTemporalResponse> listar(Integer idZona, Long idUsuario) {
		OffsetDateTime ahora = OffsetDateTime.now(reloj);
		List<AsignacionTemporal> asignaciones;
		if (idZona != null) {
			asignaciones = asignacionTemporalDao.findVigentesYProgramadasDeZona(idZona, ahora).stream()
					.filter(a -> idUsuario == null || idUsuario.equals(a.getUsuario().getIdUsuario()))
					.toList();
		} else if (idUsuario != null) {
			asignaciones = asignacionTemporalDao.findVigentesYProgramadasDeUsuario(idUsuario, ahora);
		} else {
			asignaciones = asignacionTemporalDao.findVigentesYProgramadas(ahora);
		}
		return asignaciones.stream().map(a -> AsignacionTemporalResponse.desde(a, ahora)).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public ZonaEfectiva zonaEfectiva(Usuario vigilante) {
		return vigente(vigilante.getIdUsuario())
				.map(a -> new ZonaEfectiva(a.getZona(), a))
				.orElseGet(() -> new ZonaEfectiva(vigilante.getZona(), null));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<CoberturaResponse> coberturaVigente(Long idUsuario) {
		return vigente(idUsuario).map(CoberturaResponse::desde);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<Long, CoberturaResponse> coberturasVigentes(Collection<Long> idsUsuario) {
		if (idsUsuario.isEmpty()) {
			return Map.of();
		}
		return asignacionTemporalDao.findVigentesDe(idsUsuario, OffsetDateTime.now(reloj)).stream()
				.collect(Collectors.toMap(a -> a.getUsuario().getIdUsuario(), CoberturaResponse::desde,
						(primera, segunda) -> primera));
	}

	// La BD impide solapamientos: a lo sumo una vigente; si hubiera más, se toma la primera
	private Optional<AsignacionTemporal> vigente(Long idUsuario) {
		return asignacionTemporalDao.findVigentes(idUsuario, OffsetDateTime.now(reloj)).stream().findFirst();
	}

	private static String iso(OffsetDateTime fecha) {
		return fecha.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
	}

	// Zona para el detalle de auditoría (id y nombre, para leerlo sin cruzar tablas)
	private static Map<String, Object> zonaAuditoria(Zona zona) {
		Map<String, Object> datos = new LinkedHashMap<>();
		datos.put("idZona", zona != null ? zona.getIdZona() : null);
		datos.put("nombreZona", zona != null ? zona.getNombreZona() : null);
		return datos;
	}

}
