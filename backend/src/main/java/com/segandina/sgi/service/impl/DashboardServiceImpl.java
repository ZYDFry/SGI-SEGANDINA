package com.segandina.sgi.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.segandina.sgi.dao.ConteoAgrupado;
import com.segandina.sgi.dao.ConteoDiario;
import com.segandina.sgi.dao.DespliegueZonaDao;
import com.segandina.sgi.dao.GestionEstadisticasDao.EventosGestion;
import com.segandina.sgi.dao.GestionEstadisticasDao.FotoGestion;
import com.segandina.sgi.dao.GestionEstadisticasDao.TiemposCaso;
import com.segandina.sgi.dao.IncidenciaDao;
import com.segandina.sgi.dao.NivelGravedadDao;
import com.segandina.sgi.dto.request.Agrupacion;
import com.segandina.sgi.dto.request.IncidenciaFiltro;
import com.segandina.sgi.dto.request.Periodo;
import com.segandina.sgi.dto.request.RangoFechas;
import com.segandina.sgi.dto.response.CargaZonaResponse;
import com.segandina.sgi.dto.response.ConteoResponse;
import com.segandina.sgi.dto.response.DespliegueZonaResponse;
import com.segandina.sgi.dto.response.GestionKpisResponse;
import com.segandina.sgi.dto.response.KpisResponse;
import com.segandina.sgi.dto.response.SerieTiempoResponse;
import com.segandina.sgi.model.DespliegueZona;
import com.segandina.sgi.model.NivelGravedad;
import com.segandina.sgi.service.DashboardService;

@Service
public class DashboardServiceImpl implements DashboardService {

	private static final Sort ORDEN_GRAVEDAD = Sort.by("orden");
	private static final Sort ORDEN_ZONA = Sort.by(Sort.Order.asc("nombreZona").ignoreCase());

	// Zonas con incidencias y sin vigilantes primero; luego más incidencias por vigilante; luego por nombre
	private static final Comparator<CargaZonaResponse> ORDEN_CARGA = Comparator
			.comparing((CargaZonaResponse c) -> !(c.vigilantesActivos() == 0 && c.incidencias() > 0))
			.thenComparing(c -> c.incidenciasPorVigilante() != null ? c.incidenciasPorVigilante() : 0.0,
					Comparator.reverseOrder())
			.thenComparing(c -> c.nombreZona().toLowerCase());

	private final IncidenciaDao incidenciaDao;
	private final NivelGravedadDao nivelGravedadDao;
	private final DespliegueZonaDao despliegueZonaDao;
	private final Clock reloj;

	public DashboardServiceImpl(IncidenciaDao incidenciaDao, NivelGravedadDao nivelGravedadDao,
			DespliegueZonaDao despliegueZonaDao, Clock reloj) {
		this.incidenciaDao = incidenciaDao;
		this.nivelGravedadDao = nivelGravedadDao;
		this.despliegueZonaDao = despliegueZonaDao;
		this.reloj = reloj;
	}

	@Override
	@Transactional(readOnly = true)
	public KpisResponse kpis(IncidenciaFiltro filtro) {
		RangoFechas rango = rango(filtro);
		RangoFechas hoy = RangoFechas.resolver(Periodo.HOY, null, null, reloj);
		long incidenciasHoy = incidenciaDao.count(IncidenciaDao.conFiltros(hoy, filtro));
		long incidenciasPeriodo = incidenciaDao.count(IncidenciaDao.conFiltros(rango, filtro));
		RangoFechas anterior = rango.anterior();
		long incidenciasAnterior = incidenciaDao.count(IncidenciaDao.conFiltros(anterior, filtro));

		Map<Long, Long> porNivel = incidenciaDao.contarPorNivel(rango, filtro).stream()
				.collect(Collectors.toMap(ConteoAgrupado::id, ConteoAgrupado::total));
		List<KpisResponse.ConteoGravedad> porGravedad = new ArrayList<>();
		for (NivelGravedad nivel : nivelGravedadDao.findAll(ORDEN_GRAVEDAD)) {
			long total = porNivel.getOrDefault(nivel.getIdNivelGravedad().longValue(), 0L);
			if (Boolean.TRUE.equals(nivel.getEstadoActivo()) || total > 0) {
				porGravedad.add(new KpisResponse.ConteoGravedad(nivel.getIdNivelGravedad(), nivel.getNombreNivel(),
						nivel.getOrden(), total));
			}
		}
		return new KpisResponse(rango.desde(), rango.hasta(), incidenciasHoy, incidenciasPeriodo, anterior.desde(),
				anterior.hasta(), incidenciasAnterior, porGravedad);
	}

	@Override
	@Transactional(readOnly = true)
	public List<ConteoResponse> incidenciasPorZona(IncidenciaFiltro filtro) {
		return incidenciaDao.contarPorZona(rango(filtro), filtro).stream().map(ConteoResponse::desde).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<ConteoResponse> incidenciasPorTipo(IncidenciaFiltro filtro) {
		return incidenciaDao.contarPorTipo(rango(filtro), filtro).stream().map(ConteoResponse::desde).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public SerieTiempoResponse incidenciasPorTiempo(IncidenciaFiltro filtro, Agrupacion agrupacion) {
		RangoFechas rango = rango(filtro);
		Agrupacion usada = agrupacion != null ? agrupacion : Agrupacion.porDefecto(rango);
		Map<LocalDate, Long> porDia = incidenciaDao.contarPorDia(rango, filtro).stream()
				.collect(Collectors.toMap(ConteoDiario::dia, ConteoDiario::total, Long::sum));

		List<SerieTiempoResponse.Punto> puntos = new ArrayList<>();
		LocalDate inicio = rango.desde();
		while (!inicio.isAfter(rango.hasta())) {
			LocalDate fin = finDeTramo(inicio, usada);
			if (fin.isAfter(rango.hasta())) {
				fin = rango.hasta();
			}
			long total = 0;
			for (LocalDate dia = inicio; !dia.isAfter(fin); dia = dia.plusDays(1)) {
				total += porDia.getOrDefault(dia, 0L);
			}
			puntos.add(new SerieTiempoResponse.Punto(inicio, fin, total));
			inicio = fin.plusDays(1);
		}
		return new SerieTiempoResponse(usada, rango.desde(), rango.hasta(), puntos);
	}

	@Override
	@Transactional(readOnly = true)
	public List<DespliegueZonaResponse> despliegue() {
		return despliegueZonaDao.findAll(ORDEN_ZONA).stream().map(DespliegueZonaResponse::desde).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<CargaZonaResponse> cargaPorZona(IncidenciaFiltro filtro) {
		List<ConteoAgrupado> conteos = incidenciaDao.contarPorZona(rango(filtro), filtro);
		Integer idZona = filtro.idZona();
		Map<Integer, CargaZonaResponse> filas = new LinkedHashMap<>();
		Map<Integer, Long> porZona = conteos.stream()
				.collect(Collectors.toMap(c -> c.id().intValue(), ConteoAgrupado::total));
		for (DespliegueZona zona : despliegueZonaDao.findAll(ORDEN_ZONA)) {
			if (idZona == null || idZona.equals(zona.getIdZona())) {
				long vigilantes = zona.getVigilantesActivos() != null ? zona.getVigilantesActivos() : 0;
				long enCobertura = zona.getVigilantesEnCobertura() != null ? zona.getVigilantesEnCobertura() : 0;
				filas.put(zona.getIdZona(), CargaZonaResponse.de(zona.getIdZona(), zona.getNombreZona(),
						porZona.getOrDefault(zona.getIdZona(), 0L), vigilantes, enCobertura));
			}
		}
		// Zonas inactivas con incidencias en el rango: no están en la vista, se agregan con 0 vigilantes
		for (ConteoAgrupado conteo : conteos) {
			filas.putIfAbsent(conteo.id().intValue(),
					CargaZonaResponse.de(conteo.id().intValue(), conteo.nombre(), conteo.total(), 0, 0));
		}
		return filas.values().stream().sorted(ORDEN_CARGA).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public GestionKpisResponse gestion(IncidenciaFiltro filtro) {
		RangoFechas rango = rango(filtro);
		FotoGestion foto = incidenciaDao.fotoActual(filtro, OffsetDateTime.now(reloj));
		EventosGestion eventos = incidenciaDao.eventosEnRango(rango, filtro);
		List<TiemposCaso> casos = incidenciaDao.tiemposDeCasos(rango, filtro);

		List<Double> horasAtencion = new ArrayList<>();
		List<Double> horasResolucion = new ArrayList<>();
		long resueltas = 0;
		long reabiertas = 0;
		for (TiemposCaso caso : casos) {
			if (caso.primeraAtencion() != null) {
				horasAtencion.add(horas(caso.fechaRegistro(), caso.primeraAtencion()));
			}
			if (caso.primeraResolucion() != null) {
				horasResolucion.add(horas(caso.fechaRegistro(), caso.primeraResolucion()));
				resueltas++;
				if (caso.reaperturas() > 0) {
					reabiertas++;
				}
			}
		}
		Double promedio = horasResolucion.isEmpty() ? null
				: redondear(horasResolucion.stream().mapToDouble(Double::doubleValue).average().orElseThrow(), 2);
		Double tasa = resueltas == 0 ? null : redondear((double) reabiertas / resueltas, 4);

		List<GestionKpisResponse.TramoAntiguedad> antiguedad = List.of(
				new GestionKpisResponse.TramoAntiguedad("MENOS_24H", "Menos de 24 h", foto.pendientesMenos24h()),
				new GestionKpisResponse.TramoAntiguedad("DE_1_A_3_DIAS", "1 a 3 días", foto.pendientes1a3d()),
				new GestionKpisResponse.TramoAntiguedad("DE_3_A_7_DIAS", "3 a 7 días", foto.pendientes3a7d()),
				new GestionKpisResponse.TramoAntiguedad("MAS_7_DIAS", "Más de 7 días", foto.pendientesMas7d()));
		return new GestionKpisResponse(rango.desde(), rango.hasta(), foto.registradas() + foto.enAtencion(),
				foto.registradas(), foto.enAtencion(), foto.resueltas(), eventos.cerradas(), eventos.reaperturas(),
				mediana(horasAtencion), mediana(horasResolucion), promedio, tasa, antiguedad);
	}

	/**
	 * Mediana de una lista de valores: el valor central o, con cantidad par, el promedio de los dos centrales.
	 *
	 * @param valores valores en cualquier orden (no se modifica)
	 * @return la mediana redondeada a 2 decimales, o {@code null} si la lista está vacía
	 */
	static Double mediana(List<Double> valores) {
		if (valores.isEmpty()) {
			return null;
		}
		List<Double> ordenados = valores.stream().sorted().toList();
		int medio = ordenados.size() / 2;
		double valor = ordenados.size() % 2 == 1 ? ordenados.get(medio)
				: (ordenados.get(medio - 1) + ordenados.get(medio)) / 2;
		return redondear(valor, 2);
	}

	private static double horas(OffsetDateTime desde, OffsetDateTime hasta) {
		return Duration.between(desde, hasta).toSeconds() / 3600.0;
	}

	private static double redondear(double valor, int decimales) {
		return BigDecimal.valueOf(valor).setScale(decimales, RoundingMode.HALF_UP).doubleValue();
	}

	private RangoFechas rango(IncidenciaFiltro filtro) {
		return RangoFechas.resolver(filtro.periodo(), filtro.desde(), filtro.hasta(), reloj);
	}

	// Último día del tramo que empieza en "dia": el mismo día, el domingo de su semana o el último día de su mes
	private static LocalDate finDeTramo(LocalDate dia, Agrupacion agrupacion) {
		return switch (agrupacion) {
			case DIA -> dia;
			case SEMANA -> dia.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
			case MES -> dia.with(TemporalAdjusters.lastDayOfMonth());
		};
	}

}
