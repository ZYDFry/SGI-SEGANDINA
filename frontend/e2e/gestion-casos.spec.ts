// RF-10: pantallas de la gestión del caso.
// - CP-145 (Vigilante): "Mis incidencias" muestra el estado actual con texto, en tarjetas y en la tabla, y el detalle
//   el historial de estados sin acciones.
// - CP-147 (Supervisor y Vigilante): el Supervisor abre el caso desde el historial, lo atiende y lo resuelve con el
//   modal (validaciones bajo cada campo); el historial y el Vigilante ven RESUELTA.
// - CP-163: filtro "Estado actual" en el historial, la exportación y el dashboard (chip, advertencia, URL).
// - CP-164: sección "Atención de casos" del dashboard.
// Todo se simula con `page.route` y datos ficticios: no se escribe en la base. Las reglas reales (transiciones,
// comentario, resultado, permisos, indicadores) se prueban en el backend (CP-135 a CP-144 y CP-146, JUnit) y con
// Newman.

import { expect, test, type Page, type Request } from "@playwright/test";
import {
  ESTADOS_SIMULADOS,
  capturar,
  capturarAlFallar,
  caso,
  esperarPantalla,
  ocultarIndicadorNext,
  usarSesion,
} from "./ayudas";

capturarAlFallar();

type Codigo = keyof typeof ESTADOS_SIMULADOS;

const MOVIL = { viewport: { width: 360, height: 740 }, isMobile: true, hasTouch: true };

const ZONA = {
  idZona: 9401,
  nombreZona: "Zona Casos E2E",
  departamento: "Lima",
  provincia: "Lima",
  distrito: "Distrito E2E",
  referencia: null,
  descripcion: null,
  estadoActivo: true,
};
const TIPO = { idTipoEvento: 9401, nombreTipoEvento: "Tipo Casos E2E", estadoActivo: true };
const NIVEL = { idNivelGravedad: 9401, nombreNivel: "Media E2E", orden: 2, estadoActivo: true };
const AUTOR = { idUsuario: 9901, dni: "00000000", nombreCompleto: "Vigilante Ficticio E2E" };
const SUPERVISOR = { idUsuario: 9902, nombreCompleto: "Supervisor Ficticio E2E" };
const RESULTADOS = [
  { codigo: "ATENDIDA", nombre: "Atendida" },
  { codigo: "FALSA_ALARMA", nombre: "Falsa alarma" },
  { codigo: "DUPLICADA", nombre: "Duplicada" },
  { codigo: "DERIVADA", nombre: "Derivada" },
];

interface Cambio {
  fechaHora: string;
  usuario: { idUsuario: number; nombreCompleto: string };
  estadoAnterior: (typeof ESTADOS_SIMULADOS)[Codigo] | null;
  estadoNuevo: (typeof ESTADOS_SIMULADOS)[Codigo];
  comentario: string | null;
  resultado: { codigo: string; nombre: string } | null;
}

/** Caso simulado: el hecho, su estado y su historial; `transicion` aplica un cambio como el backend. */
class CasoSimulado {
  historial: Cambio[];
  constructor(
    readonly id: number,
    public estado: Codigo,
    previos: Cambio[] = [],
  ) {
    this.historial = [
      {
        fechaHora: "2026-11-28T08:00:00-05:00",
        usuario: { idUsuario: AUTOR.idUsuario, nombreCompleto: AUTOR.nombreCompleto },
        estadoAnterior: null,
        estadoNuevo: ESTADOS_SIMULADOS.REGISTRADA,
        comentario: null,
        resultado: null,
      },
      ...previos,
    ];
  }

  fila() {
    return {
      idIncidencia: this.id,
      fechaHora: "2026-11-28T07:55:00-05:00",
      fechaRegistro: "2026-11-28T08:00:00-05:00",
      descripcion: `Incidencia ficticia ${this.id} para la gestión del caso`,
      zona: ZONA,
      tipoEvento: TIPO,
      nivelGravedad: NIVEL,
      usuario: AUTOR,
      estadoAtencion: ESTADOS_SIMULADOS[this.estado],
    };
  }

  /** Acciones como `IncidenciaDetalleResponse`: vacías si quien consulta no gestiona. */
  acciones(gestiona: boolean) {
    if (!gestiona) return [];
    const accion = (destino: Codigo, esReapertura = false) => ({
      estadoNuevo: ESTADOS_SIMULADOS[destino],
      esReapertura,
      requiereResultado: destino === "RESUELTA",
      resultados: destino === "RESUELTA" ? RESULTADOS : [],
    });
    switch (this.estado) {
      case "REGISTRADA":
        return [accion("EN_ATENCION")];
      case "EN_ATENCION":
        return [accion("RESUELTA")];
      case "RESUELTA":
        return [accion("EN_ATENCION", true), accion("CERRADA")];
      case "CERRADA":
        return [accion("EN_ATENCION", true)];
    }
  }

  detalle(gestiona: boolean) {
    return {
      incidencia: this.fila(),
      estadoAtencion: ESTADOS_SIMULADOS[this.estado],
      accionesPermitidas: this.acciones(gestiona),
      historialEstados: this.historial,
    };
  }

  transicion(cuerpo: { estadoNuevo: Codigo; comentario: string; resultado?: string }) {
    this.historial.push({
      fechaHora: new Date().toISOString(),
      usuario: SUPERVISOR,
      estadoAnterior: ESTADOS_SIMULADOS[this.estado],
      estadoNuevo: ESTADOS_SIMULADOS[cuerpo.estadoNuevo],
      comentario: cuerpo.comentario,
      resultado: RESULTADOS.find((r) => r.codigo === cuerpo.resultado) ?? null,
    });
    this.estado = cuerpo.estadoNuevo;
  }
}

const cambio = (anterior: Codigo, nuevo: Codigo, comentario: string, resultado: string | null = null): Cambio => ({
  fechaHora: "2026-11-28T09:00:00-05:00",
  usuario: SUPERVISOR,
  estadoAnterior: ESTADOS_SIMULADOS[anterior],
  estadoNuevo: ESTADOS_SIMULADOS[nuevo],
  comentario,
  resultado: RESULTADOS.find((r) => r.codigo === resultado) ?? null,
});

/** Un caso en cada estado, con su historial coherente. */
function casosEnCadaEstado(): CasoSimulado[] {
  const atender = cambio("REGISTRADA", "EN_ATENCION", "Se envió al vigilante de turno a revisar");
  const resolver = cambio("EN_ATENCION", "RESUELTA", "Se verificó la puerta y se aseguró", "ATENDIDA");
  return [
    new CasoSimulado(9451, "REGISTRADA"),
    new CasoSimulado(9452, "EN_ATENCION", [atender]),
    new CasoSimulado(9453, "RESUELTA", [atender, resolver]),
    new CasoSimulado(9454, "CERRADA", [atender, resolver, cambio("RESUELTA", "CERRADA", "Cierre revisado por gerencia")]),
  ];
}

/**
 * Simula "Mis incidencias" y el detalle de cada caso para el Vigilante (sin acciones).
 */
async function simularMisIncidencias(page: Page, casos: CasoSimulado[]) {
  await page.route("**/api/incidencias/mias?**", (ruta) =>
    ruta.fulfill({
      json: {
        // Como `MiIncidenciaResponse`: sin `usuario`, que siempre es el propio
        contenido: casos.map((c) => ({ ...c.fila(), usuario: undefined, editableHasta: null })),
        pagina: 0,
        tamano: 20,
        totalElementos: casos.length,
        totalPaginas: 1,
      },
    }),
  );
  await page.route(/\/api\/incidencias\/\d+$/, (ruta) => {
    const id = Number(new URL(ruta.request().url()).pathname.split("/").pop());
    const encontrado = casos.find((c) => c.id === id);
    return encontrado
      ? ruta.fulfill({ json: encontrado.detalle(false) })
      : ruta.fulfill({ status: 404, json: { status: 404, mensaje: "La incidencia no existe", detalles: [] } });
  });
}

/**
 * Simula los catálogos de filtros, el historial (filtrado por `estado` si viene), el detalle de cada caso con
 * acciones, el cambio de estado y la exportación. Devuelve las peticiones para revisar sus parámetros y cuerpos.
 */
async function simularGerencia(page: Page, casos: CasoSimulado[]): Promise<Request[]> {
  const peticiones: Request[] = [];
  await page.route("**/api/catalogos/filtros", (ruta) =>
    ruta.fulfill({ json: { zonas: [ZONA], tiposEvento: [TIPO], nivelesGravedad: [NIVEL] } }),
  );
  await page.route(
    (url) => url.pathname === "/api/incidencias",
    (ruta) => {
      if (ruta.request().method() !== "GET") return ruta.fallback();
      peticiones.push(ruta.request());
      const estado = new URL(ruta.request().url()).searchParams.get("estado");
      const contenido = casos.filter((c) => !estado || c.estado === estado).map((c) => c.fila());
      return ruta.fulfill({
        json: { contenido, pagina: 0, tamano: 20, totalElementos: contenido.length, totalPaginas: contenido.length ? 1 : 0 },
      });
    },
  );
  await page.route(/\/api\/incidencias\/\d+(\/estados)?$/, async (ruta) => {
    const partes = new URL(ruta.request().url()).pathname.split("/");
    const esCambio = partes.at(-1) === "estados";
    const id = Number(esCambio ? partes.at(-2) : partes.at(-1));
    const encontrado = casos.find((c) => c.id === id);
    if (!encontrado) return ruta.fulfill({ status: 404, json: { status: 404, mensaje: "La incidencia no existe", detalles: [] } });
    if (esCambio && ruta.request().method() === "POST") {
      peticiones.push(ruta.request());
      encontrado.transicion(ruta.request().postDataJSON());
    }
    return ruta.fulfill({ json: encontrado.detalle(true) });
  });
  await page.route("**/api/reportes/excel?**", (ruta) => {
    peticiones.push(ruta.request());
    return ruta.fulfill({
      body: "excel ficticio",
      headers: {
        "content-type": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "content-disposition": 'attachment; filename="incidencias_prueba.xlsx"',
        "access-control-expose-headers": "Content-Disposition",
      },
    });
  });
  return peticiones;
}

const GESTION = {
  desde: "2026-10-30",
  hasta: "2026-11-28",
  pendientesAhora: 7,
  registradasSinAtender: 4,
  enAtencion: 3,
  resueltasSinCerrar: 2,
  cerradasEnPeriodo: 5,
  reaperturasEnPeriodo: 1,
  medianaHorasPrimeraAtencion: 1.5,
  medianaHorasResolucion: 26.25,
  promedioHorasResolucion: 60,
  tasaReapertura: 0.125,
  antiguedadPendientes: [
    { tramo: "MENOS_24H", etiqueta: "Menos de 24 h", total: 3 },
    { tramo: "DE_1_A_3_DIAS", etiqueta: "1 a 3 días", total: 2 },
    { tramo: "DE_3_A_7_DIAS", etiqueta: "3 a 7 días", total: 1 },
    { tramo: "MAS_7_DIAS", etiqueta: "Más de 7 días", total: 1 },
  ],
};

/** Simula todos los endpoints del dashboard con datos fijos. */
async function simularDashboard(page: Page): Promise<Request[]> {
  const peticiones: Request[] = [];
  await page.route("**/api/catalogos/filtros", (ruta) =>
    ruta.fulfill({ json: { zonas: [ZONA], tiposEvento: [TIPO], nivelesGravedad: [NIVEL] } }),
  );
  await page.route("**/api/dashboard/**", (ruta) => {
    peticiones.push(ruta.request());
    switch (new URL(ruta.request().url()).pathname) {
      case "/api/dashboard/kpis":
        return ruta.fulfill({
          json: {
            desde: "2026-10-30",
            hasta: "2026-11-28",
            incidenciasHoy: 1,
            incidenciasPeriodo: 12,
            desdeAnterior: "2026-09-30",
            hastaAnterior: "2026-10-29",
            incidenciasPeriodoAnterior: 10,
            porGravedad: [{ ...NIVEL, total: 12 }],
          },
        });
      case "/api/dashboard/incidencias-por-zona":
        return ruta.fulfill({ json: [{ id: ZONA.idZona, nombre: ZONA.nombreZona, total: 12 }] });
      case "/api/dashboard/incidencias-por-tipo":
        return ruta.fulfill({ json: [{ id: TIPO.idTipoEvento, nombre: TIPO.nombreTipoEvento, total: 12 }] });
      case "/api/dashboard/incidencias-por-tiempo":
        return ruta.fulfill({
          json: { agrupacion: "MES", desde: "2026-10-30", hasta: "2026-11-28", puntos: [{ inicio: "2026-10-30", fin: "2026-11-28", total: 12 }] },
        });
      case "/api/dashboard/despliegue":
        return ruta.fulfill({ json: [{ idZona: ZONA.idZona, nombreZona: ZONA.nombreZona, vigilantesActivos: 2, vigilantesEnCobertura: 0 }] });
      case "/api/dashboard/carga-por-zona":
        return ruta.fulfill({
          json: [{ idZona: ZONA.idZona, nombreZona: ZONA.nombreZona, incidencias: 12, vigilantesActivos: 2, incidenciasPorVigilante: 6, vigilantesEnCobertura: 0 }],
        });
      case "/api/dashboard/gestion":
        return ruta.fulfill({ json: GESTION });
      default:
        return ruta.fulfill({ json: [] });
    }
  });
  return peticiones;
}

function parametros(peticiones: Request[], ruta: string): URLSearchParams[] {
  return peticiones.filter((p) => new URL(p.url()).pathname === ruta).map((p) => new URL(p.url()).searchParams);
}

// ---------------------------------------------------------------------------------------------------------------

test.describe("Gestión del caso: Vigilante", () => {
  usarSesion("vigilante");

  test("CP-145 Mis incidencias muestra el estado actual con texto en el celular", async ({ page }, testInfo) => {
    caso("CP-145");
    await page.setViewportSize(MOVIL.viewport);
    const casos = casosEnCadaEstado();
    await simularMisIncidencias(page, casos);
    await page.goto("/incidencias/mias");
    await esperarPantalla(page, /\/incidencias\/mias$/);
    await ocultarIndicadorNext(page);

    const tarjetas = page.getByRole("list", { name: "Mis incidencias" }).getByRole("listitem");
    await expect(tarjetas).toHaveCount(4);
    for (const [i, nombre] of ["Registrada", "En atención", "Resuelta", "Cerrada"].entries()) {
      await expect(tarjetas.nth(i).locator("[data-estado]")).toHaveText(nombre);
    }

    // El detalle trae el historial de estados, de solo lectura
    const cerrada = tarjetas.nth(3);
    await cerrada.getByRole("button", { name: "Ver detalle" }).click();
    const linea = cerrada.getByRole("list", { name: "Historial de estados" });
    await expect(linea.getByRole("listitem")).toHaveCount(4);
    await expect(linea).toContainText("Registro inicial");
    await expect(linea).toContainText("De Resuelta a Cerrada");
    await expect(linea).toContainText("Resultado: Atendida");
    await expect(linea).toContainText("Cierre revisado por gerencia");
    await expect(page.getByRole("button", { name: /^(Atender|Resolver|Cerrar|Reabrir)$/ })).toHaveCount(0);
    const anchos = await page.evaluate(() => ({ documento: document.documentElement.scrollWidth, ventana: window.innerWidth }));
    expect(anchos.documento, "sin desplazamiento horizontal").toBeLessThanOrEqual(anchos.ventana);
    await capturar(page, testInfo, "CP-145_mis_incidencias_estado_360", { paginaCompleta: true });
  });

  test("CP-145 Mis incidencias muestra la columna Estado en la tabla", async ({ page }, testInfo) => {
    caso("CP-145");
    await page.setViewportSize({ width: 1280, height: 800 });
    await simularMisIncidencias(page, casosEnCadaEstado());
    await page.goto("/incidencias/mias");
    await esperarPantalla(page, /\/incidencias\/mias$/);

    const tabla = page.getByRole("table");
    await expect(tabla.getByRole("columnheader", { name: "Estado" })).toBeVisible();
    const filas = tabla.locator("tbody tr");
    for (const [i, nombre] of ["Registrada", "En atención", "Resuelta", "Cerrada"].entries()) {
      await expect(filas.nth(i).locator("[data-estado]")).toHaveText(nombre);
    }
    await capturar(page, testInfo, "CP-145_mis_incidencias_estado_tabla");
  });

  test("CP-147 el Vigilante autor ve su caso RESUELTA y su historial, sin acciones", async ({ page }, testInfo) => {
    caso("CP-147");
    await page.setViewportSize(MOVIL.viewport);
    const resuelta = casosEnCadaEstado()[2];
    await simularMisIncidencias(page, [resuelta]);
    await page.goto(`/incidencias/${resuelta.id}`);
    await esperarPantalla(page, new RegExp(`/incidencias/${resuelta.id}$`));
    await ocultarIndicadorNext(page);

    await expect(page.getByTestId("estado-actual")).toHaveText("Resuelta");
    await expect(page.getByRole("heading", { name: "Acciones" })).toHaveCount(0);
    await expect(page.getByRole("list", { name: "Historial de estados" }).getByRole("listitem")).toHaveCount(3);
    const barra = page.getByRole("navigation", { name: "Navegación inferior" });
    await expect(barra.getByRole("link", { name: "Mis incidencias", exact: true })).toHaveAttribute("aria-current", "page");
    await capturar(page, testInfo, "CP-147_vigilante_ve_resuelta", { paginaCompleta: true });
  });
});

test.describe("Gestión del caso: Supervisor", () => {
  usarSesion("supervisor");

  test("CP-147 el Supervisor atiende y resuelve un caso desde el historial", async ({ page }, testInfo) => {
    caso("CP-147");
    const nuevo = new CasoSimulado(9471, "REGISTRADA");
    const peticiones = await simularGerencia(page, [nuevo]);
    await page.goto("/historial");
    await esperarPantalla(page, /\/historial$/);

    const fila = page.locator("tbody tr").first();
    await expect(fila.locator("[data-estado]")).toHaveText("Registrada");
    await fila.getByRole("link", { name: "Abrir caso" }).click();
    await esperarPantalla(page, /\/incidencias\/9471$/);
    await expect(page.getByTestId("titulo-pantalla")).toHaveText("Historial");
    await expect(page.getByTestId("estado-actual")).toHaveText("Registrada");
    // Desde REGISTRADA solo se puede atender
    const acciones = page.getByRole("region", { name: "Acciones" });
    await expect(acciones.getByRole("button")).toHaveText(["Atender"]);

    // Atender: el comentario es obligatorio y de al menos 10 caracteres
    await acciones.getByRole("button", { name: "Atender" }).click();
    const modal = page.getByRole("dialog", { name: "Atender caso N.° 9471" });
    await modal.getByRole("button", { name: "Atender" }).click();
    await expect(modal.locator("#error-comentario")).toHaveText("Este campo es obligatorio");
    await modal.locator("#comentario").fill("Corto");
    await expect(modal.locator("#error-comentario")).toHaveText("El comentario debe tener al menos 10 caracteres");
    await capturar(page, testInfo, "CP-147_atender_validacion");
    await modal.locator("#comentario").fill("  Se envió al vigilante de turno a revisar  ");
    await modal.getByRole("button", { name: "Atender" }).click();
    await expect(page.getByText("Caso pasado a En atención.")).toBeVisible();
    await expect(page.getByTestId("estado-actual")).toHaveText("En atención");

    // Resolver: además pide el resultado
    await acciones.getByRole("button", { name: "Resolver" }).click();
    const resolver = page.getByRole("dialog", { name: "Resolver caso N.° 9471" });
    // El foco empieza en "Resultado": al pasar al comentario sin elegir, el aviso aparece y el botón se desactiva
    await expect(resolver.getByRole("radio").first()).toBeFocused();
    await resolver.locator("#comentario").fill("Se verificó la zona: no había nadie");
    await expect(resolver.locator("#error-resultado")).toHaveText("Es obligatorio al pasar a Resuelta");
    await expect(resolver.getByRole("button", { name: "Resolver" })).toBeDisabled();
    await expect(resolver.getByText("Revisa el campo Resultado: Es obligatorio al pasar a Resuelta")).toBeVisible();
    await resolver.getByRole("radio", { name: "Falsa alarma" }).click();
    await expect(resolver.locator("#error-resultado")).toHaveCount(0);
    await capturar(page, testInfo, "CP-147_resolver_modal");
    await resolver.getByRole("button", { name: "Resolver" }).click();
    await expect(page.getByText("Caso pasado a Resuelta.")).toBeVisible();
    await expect(page.getByTestId("estado-actual")).toHaveText("Resuelta");
    await expect(acciones.getByRole("button")).toHaveText(["Reabrir", "Cerrar"]);

    // Lo enviado: estado nuevo, comentario recortado y el resultado solo al resolver
    const cuerpos = peticiones.filter((p) => p.method() === "POST").map((p) => p.postDataJSON());
    expect(cuerpos).toEqual([
      { estadoNuevo: "EN_ATENCION", comentario: "Se envió al vigilante de turno a revisar" },
      { estadoNuevo: "RESUELTA", comentario: "Se verificó la zona: no había nadie", resultado: "FALSA_ALARMA" },
    ]);

    const linea = page.getByRole("list", { name: "Historial de estados" });
    await expect(linea.getByRole("listitem")).toHaveCount(3);
    await expect(linea).toContainText("De En atención a Resuelta");
    await expect(linea).toContainText("Resultado: Falsa alarma");
    await capturar(page, testInfo, "CP-147_caso_resuelto", { paginaCompleta: true });

    // De vuelta en el historial, la fila muestra el estado nuevo
    await page.getByRole("button", { name: "← Volver" }).click();
    await esperarPantalla(page, /\/historial$/);
    await expect(page.locator("tbody tr").first().locator("[data-estado]")).toHaveText("Resuelta");
    await capturar(page, testInfo, "CP-147_historial_resuelta");
  });

  test("CP-147 reabrir pide el motivo de la reapertura", async ({ page }) => {
    caso("CP-147");
    const cerrada = casosEnCadaEstado()[3];
    await simularGerencia(page, [cerrada]);
    await page.goto(`/incidencias/${cerrada.id}`);
    await esperarPantalla(page, new RegExp(`/incidencias/${cerrada.id}$`));

    await page.getByRole("region", { name: "Acciones" }).getByRole("button", { name: "Reabrir" }).click();
    const modal = page.getByRole("dialog", { name: `Reabrir caso N.° ${cerrada.id}` });
    await expect(modal.getByText("Motivo de la reapertura", { exact: true })).toBeVisible();
    await expect(modal.getByRole("radiogroup", { name: "Resultado" })).toHaveCount(0);
    await modal.locator("#comentario").fill("Volvió");
    await modal.getByRole("button", { name: "Reabrir" }).click();
    await expect(modal.locator("#error-comentario")).toHaveText(
      "El motivo de la reapertura debe tener al menos 10 caracteres",
    );
    await modal.locator("#comentario").fill("El cliente reportó que el hecho se repitió");
    await modal.getByRole("button", { name: "Reabrir" }).click();
    await expect(page.getByTestId("estado-actual")).toHaveText("En atención");
    await expect(page.getByRole("list", { name: "Historial de estados" })).toContainText(
      "Motivo de la reapertura: El cliente reportó que el hecho se repitió",
    );
  });

  test("CP-163 el filtro Estado actual se aplica al historial, la URL y la exportación", async ({ page }, testInfo) => {
    caso("CP-163");
    const peticiones = await simularGerencia(page, casosEnCadaEstado());
    await page.goto("/historial");
    await esperarPantalla(page, /\/historial$/);
    await expect(page.locator("tbody tr")).toHaveCount(4);

    await page.locator("#filtro-estado").selectOption("EN_ATENCION");
    await expect(page).toHaveURL(/[?&]estado=EN_ATENCION/);
    await expect(page.locator("tbody tr")).toHaveCount(1);
    await expect(page.locator("[data-chip='estado']")).toContainText("Estado actual: En atención");
    await expect(page.getByTestId("advertencia-estado")).toContainText("Solo incidencias que hoy están en atención");
    expect(parametros(peticiones, "/api/incidencias").at(-1)?.get("estado")).toBe("EN_ATENCION");

    await page.getByRole("button", { name: "Exportar Excel" }).click();
    await expect(page.getByText(/Se descargó .* con los filtros vigentes/)).toBeVisible();
    expect(parametros(peticiones, "/api/reportes/excel").at(-1)?.get("estado")).toBe("EN_ATENCION");
    await capturar(page, testInfo, "CP-163_historial_filtro_estado");

    // El × del chip quita el filtro
    await page.getByRole("button", { name: "Quitar filtro Estado actual: En atención" }).click();
    await expect(page).not.toHaveURL(/estado=/);
    await expect(page.locator("tbody tr")).toHaveCount(4);

    // Un estado desconocido en la URL se ignora
    await page.goto("/historial?estado=EN_REVISION");
    await esperarPantalla(page, /\/historial/);
    await expect(page.locator("#filtro-estado")).toHaveValue("");
    expect(parametros(peticiones, "/api/incidencias").at(-1)?.has("estado")).toBe(false);
  });

  test("CP-163 el dashboard conserva el estado en la URL y en Ver en historial", async ({ page }, testInfo) => {
    caso("CP-163");
    const peticiones = await simularDashboard(page);
    await page.goto("/dashboard?estado=RESUELTA");
    await esperarPantalla(page, /\/dashboard/);

    await expect(page.locator("#filtro-estado")).toHaveValue("RESUELTA");
    await expect(page.getByTestId("barra-filtros").locator("[data-chip='estado']")).toContainText("Estado actual: Resuelta");
    await expect(page.getByTestId("advertencia-estado")).toContainText("Solo incidencias que hoy están resueltas");
    await expect(page.getByRole("link", { name: "Ver en historial" })).toHaveAttribute("href", /estado=RESUELTA/);
    expect(parametros(peticiones, "/api/dashboard/kpis").at(-1)?.get("estado")).toBe("RESUELTA");
    expect(parametros(peticiones, "/api/dashboard/gestion").at(-1)?.has("estado")).toBe(false);
    await capturar(page, testInfo, "CP-163_dashboard_filtro_estado");
  });

  test("CP-164 el dashboard muestra la sección Atención de casos y filtra por estado", async ({ page }, testInfo) => {
    caso("CP-164");
    const peticiones = await simularDashboard(page);
    await page.setViewportSize({ width: 1366, height: 900 });
    await page.goto("/dashboard");
    await esperarPantalla(page, /\/dashboard$/);

    await expect(page.getByRole("heading", { name: "Lo que ocurrió", level: 2 })).toBeVisible();
    const seccion = page.getByTestId("atencion-casos");
    await expect(seccion.getByRole("heading", { name: "Atención de casos", level: 2 })).toBeVisible();
    await expect(seccion).toContainText("Pendientes ahora7");
    await expect(seccion).toContainText("Registradas sin atender4");
    await expect(seccion).toContainText("Cerradas en el periodo5");
    await expect(seccion).toContainText("Tasa de reapertura: 12.5 %");
    await expect(seccion).toContainText("1.5 h");
    await expect(seccion).toContainText("26.3 h");
    await expect(seccion).toContainText("2.5 días");
    await expect(seccion.getByRole("img", { name: /Antigüedad de los pendientes: Menos de 24 h 3, 1 a 3 días 2/ })).toBeVisible();
    await capturar(page, testInfo, "CP-164_atencion_de_casos", { paginaCompleta: true });

    // Clic en "En atención": filtra el panel; la sección no se vuelve a consultar porque ignora el estado
    const consultasGestion = parametros(peticiones, "/api/dashboard/gestion").length;
    await seccion.getByRole("button", { name: /En atención/ }).click();
    await expect(page).toHaveURL(/[?&]estado=EN_ATENCION/);
    await expect(seccion.getByRole("button", { name: /En atención/ })).toHaveAttribute("aria-pressed", "true");
    await expect(page.getByTestId("aviso-gestion-estado")).toBeVisible();
    await expect(page.locator("[data-aviso='estado']").first()).toContainText("Estado actual: En atención");
    expect(parametros(peticiones, "/api/dashboard/gestion").length).toBe(consultasGestion);
    expect(parametros(peticiones, "/api/dashboard/kpis").at(-1)?.get("estado")).toBe("EN_ATENCION");

    // Otro clic en la misma tarjeta quita el filtro
    await seccion.getByRole("button", { name: /En atención/ }).click();
    await expect(page).not.toHaveURL(/estado=/);
  });
});
