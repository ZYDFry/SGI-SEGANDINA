package com.segandina.sgi.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.segandina.sgi.config.RelojConfig;
import com.segandina.sgi.dao.IncidenciaDao;
import com.segandina.sgi.dao.IncidenciaEstadoDao;
import com.segandina.sgi.dao.UsuarioDao;
import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.Periodo;
import com.segandina.sgi.dto.request.RangoFechas;
import com.segandina.sgi.dto.response.ArchivoReporte;
import com.segandina.sgi.dto.response.IncidenciaHistorialResponse;
import com.segandina.sgi.exception.ReglaNegocioException;
import com.segandina.sgi.export.DatosReporte;
import com.segandina.sgi.export.ExportadorReporte;
import com.segandina.sgi.export.FilaReporte;
import com.segandina.sgi.export.FormatoReporte;
import com.segandina.sgi.model.AccionAuditoria;
import com.segandina.sgi.model.Incidencia;
import com.segandina.sgi.model.ResultadoResolucion;
import com.segandina.sgi.model.Usuario;
import com.segandina.sgi.service.AuditoriaService;
import com.segandina.sgi.service.ReporteService;

@Service
public class ReporteServiceImpl implements ReporteService {

	// Ids por consulta de resoluciones, para no armar un IN demasiado largo
	private static final int BLOQUE_IDS = 1000;

	private final IncidenciaDao incidenciaDao;
	private final IncidenciaEstadoDao incidenciaEstadoDao;
	private final UsuarioDao usuarioDao;
	private final AuditoriaService auditoriaService;
	private final Clock reloj;
	private final Map<FormatoReporte, ExportadorReporte> exportadores = new EnumMap<>(FormatoReporte.class);

	public ReporteServiceImpl(IncidenciaDao incidenciaDao, IncidenciaEstadoDao incidenciaEstadoDao,
			UsuarioDao usuarioDao, AuditoriaService auditoriaService, Clock reloj, List<ExportadorReporte> exportadores) {
		this.incidenciaDao = incidenciaDao;
		this.incidenciaEstadoDao = incidenciaEstadoDao;
		this.usuarioDao = usuarioDao;
		this.auditoriaService = auditoriaService;
		this.reloj = reloj;
		for (ExportadorReporte exportador : exportadores) {
			if (this.exportadores.put(exportador.formato(), exportador) != null) {
				throw new IllegalStateException("Hay más de un exportador para " + exportador.formato());
			}
		}
	}

	@Override
	@Transactional
	public ArchivoReporte exportar(FormatoReporte formato, IncidenciaFiltro filtro, Long idUsuario) {
		ExportadorReporte exportador = exportadores.get(formato);
		if (exportador == null) {
			throw new IllegalStateException("No hay exportador para " + formato);
		}
		Usuario actor = SoporteServicio.actor(usuarioDao, idUsuario);
		RangoFechas rango = RangoFechas.resolver(filtro.periodo(), filtro.desde(), filtro.hasta(), reloj);

		Specification<Incidencia> spec = IncidenciaDao.conFiltros(rango, filtro);
		long total = incidenciaDao.count(spec);
		if (total > MAX_FILAS) {
			throw new ReglaNegocioException("El reporte tendría " + total + " incidencias y el máximo es " + MAX_FILAS
					+ "; acote el periodo o los filtros");
		}
		List<FilaReporte> filas = conResolucion(incidenciaDao.findAll(spec, IncidenciaDao.ORDEN_HISTORIAL).stream()
				.map(IncidenciaHistorialResponse::desde)
				.toList());

		OffsetDateTime ahora = OffsetDateTime.now(reloj);
		Periodo periodo = filtro.periodo() != null ? filtro.periodo() : RangoFechas.PERIODO_POR_DEFECTO;
		byte[] contenido = exportador.exportar(new DatosReporte(periodo, rango, filtro.estado(), ahora, filas));

		auditoriaService.registrar(AccionAuditoria.EXPORTAR_REPORTE, detalle(formato, periodo, rango, filtro,
				filas.size()), null, actor);

		LocalDate hoy = ahora.atZoneSameInstant(RelojConfig.ZONA_LIMA).toLocalDate();
		return new ArchivoReporte(PREFIJO_ARCHIVO + hoy + "." + formato.extension(), formato, contenido);
	}

	// Agrega a cada incidencia su resolución vigente: la última vez que pasó a RESUELTA, solo si sigue resuelta o
	// cerrada (si se reabrió, la resolución anterior ya no vale)
	private List<FilaReporte> conResolucion(List<IncidenciaHistorialResponse> incidencias) {
		List<Long> ids = incidencias.stream()
				.filter(i -> i.estadoAtencion() != null && !i.estadoAtencion().pendiente())
				.map(IncidenciaHistorialResponse::idIncidencia)
				.toList();
		Map<Long, Object[]> ultimaResolucion = new HashMap<>();
		for (int desde = 0; desde < ids.size(); desde += BLOQUE_IDS) {
			List<Long> bloque = ids.subList(desde, Math.min(desde + BLOQUE_IDS, ids.size()));
			// Vienen en orden cronológico: la última que se guarda es la más reciente
			for (Object[] fila : incidenciaEstadoDao.buscarResoluciones(bloque)) {
				ultimaResolucion.put((Long) fila[0], fila);
			}
		}
		return incidencias.stream().map(i -> {
			Object[] resolucion = ultimaResolucion.get(i.idIncidencia());
			return resolucion == null ? FilaReporte.sinResolucion(i)
					: new FilaReporte(i, (OffsetDateTime) resolucion[1], (ResultadoResolucion) resolucion[2]);
		}).toList();
	}

	// LinkedHashMap porque los filtros no enviados se guardan como null y así el JSON conserva el orden
	private static Map<String, Object> detalle(FormatoReporte formato, Periodo periodo, RangoFechas rango,
			IncidenciaFiltro filtro, int totalRegistros) {
		Map<String, Object> detalle = new LinkedHashMap<>();
		detalle.put("formato", formato.name());
		detalle.put("periodo", periodo.name());
		detalle.put("desde", rango.desde().toString());
		detalle.put("hasta", rango.hasta().toString());
		detalle.put("idZona", filtro.idZona());
		detalle.put("idNivelGravedad", filtro.idNivelGravedad());
		detalle.put("idTipoEvento", filtro.idTipoEvento());
		detalle.put("estado", filtro.estado() != null ? filtro.estado().name() : null);
		detalle.put("totalRegistros", totalRegistros);
		return detalle;
	}

}
