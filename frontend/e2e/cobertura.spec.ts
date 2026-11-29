// RF-07 y RF-03: coberturas temporales de vigilantes en otra zona.
// - CP-161 (Supervisor) y CP-162 (Vigilante, en el celular) simulan la API con `page.route` y datos ficticios: no
//   dependen de la base ni escriben en ella. Las reglas reales (vigencia, solapamientos, cancelación, registro en la
//   zona cubierta) se prueban en el backend (JUnit) y con Newman --temporal (CP-148 a CP-153).

import { expect, test, type Page, type Request } from "@playwright/test";
import { capturar, capturarAlFallar, caso, esperarPantalla, ocultarIndicadorNext, usarSesion } from "./ayudas";

capturarAlFallar();

const ZONA = (idZona: number, nombreZona: string) => ({
  idZona,
  nombreZona,
  departamento: "Lima",
  provincia: "Lima",
  distrito: "Distrito E2E",
  referencia: null,
  descripcion: null,
  estadoActivo: true,
});

const ZONAS = [ZONA(9101, "Zona Norte E2E"), ZONA(9102, "Zona Sur E2E")];

/** "AAAA-MM-DDTHH:mm" en la hora del navegador (America/Lima en la configuración), desplazado en horas. */
async function valorLocal(page: Page, horas: number): Promise<string> {
  return page.evaluate((h) => {
    const fecha = new Date(Date.now() + h * 3_600_000);
    const dos = (n: number) => String(n).padStart(2, "0");
    return `${fecha.getFullYear()}-${dos(fecha.getMonth() + 1)}-${dos(fecha.getDate())}T${dos(fecha.getHours())}:${dos(fecha.getMinutes())}`;
  }, horas);
}

const EN_UNA_HORA = new Date(Date.now() + 3_600_000).toISOString();
const MANANA = new Date(Date.now() + 24 * 3_600_000).toISOString();
const PASADO = new Date(Date.now() + 48 * 3_600_000).toISOString();

interface CoberturaSimulada {
  idAsignacion: number;
  idUsuario: number;
  nombreVigilante: string;
  idZonaBase: number;
  nombreZonaBase: string;
  idZona: number;
  nombreZona: string;
  desde: string;
  hasta: string;
  motivo: string;
  estado: "VIGENTE" | "PROGRAMADA";
  registradoPor: string;
  fechaRegistro: string;
  fechaCancelacion: string | null;
}

/** Simula la pantalla de la Zona Sur: un vigilante propio cubre la Zona Norte y otro de la Norte cubre la Sur. */
async function simularZona(page: Page): Promise<Request[]> {
  const peticiones: Request[] = [];
  const coberturas: CoberturaSimulada[] = [
    {
      idAsignacion: 9801,
      idUsuario: 9903,
      nombreVigilante: "Carlos Soto E2E",
      idZonaBase: 9101,
      nombreZonaBase: "Zona Norte E2E",
      idZona: 9102,
      nombreZona: "Zona Sur E2E",
      desde: new Date(Date.now() - 3_600_000).toISOString(),
      hasta: EN_UNA_HORA,
      motivo: "Reemplazo ficticio de prueba E2E",
      estado: "VIGENTE",
      registradoPor: "Supervisor Ficticio E2E",
      fechaRegistro: new Date().toISOString(),
      fechaCancelacion: null,
    },
  ];
  await page.route("**/api/catalogos/filtros", (r) => r.fulfill({ json: { zonas: ZONAS, tiposEvento: [], nivelesGravedad: [] } }));
  await page.route(
    (url) => url.pathname.startsWith("/api/dashboard/") || url.pathname === "/api/incidencias",
    (ruta) => {
      const url = new URL(ruta.request().url());
      if (url.pathname === "/api/dashboard/zonas/9102") return ruta.fulfill({ json: ZONAS[1] });
      if (url.pathname === "/api/dashboard/carga-por-zona") {
        // Zona efectiva: Luis cubre otra zona y Carlos cubre esta → 1 vigilante, 1 en cobertura
        return ruta.fulfill({
          json: [{ idZona: 9102, nombreZona: "Zona Sur E2E", incidencias: 3, vigilantesActivos: 1, incidenciasPorVigilante: 3, vigilantesEnCobertura: 1 }],
        });
      }
      if (url.pathname === "/api/dashboard/vigilantes") {
        const todos = [
          {
            idUsuario: 9901, nombres: "Luis", apellidoPaterno: "Rojas", apellidoMaterno: "E2E", idZona: 9102,
            nombreZona: "Zona Sur E2E", estadoActivo: true,
            cobertura: { idAsignacion: 9800, idZona: 9101, nombreZona: "Zona Norte E2E", hasta: MANANA },
          },
          {
            idUsuario: 9903, nombres: "Carlos", apellidoPaterno: "Soto", apellidoMaterno: "E2E", idZona: 9101,
            nombreZona: "Zona Norte E2E", estadoActivo: true, cobertura: null,
          },
          {
            idUsuario: 9904, nombres: "Rosa", apellidoPaterno: "Díaz", apellidoMaterno: "E2E", idZona: 9101,
            nombreZona: "Zona Norte E2E", estadoActivo: true, cobertura: null,
          },
        ];
        const idZona = url.searchParams.get("idZona");
        return ruta.fulfill({ json: todos.filter((v) => !idZona || v.idZona === Number(idZona)) });
      }
      if (url.pathname === "/api/incidencias") {
        return ruta.fulfill({ json: { contenido: [], pagina: 0, tamano: 5, totalElementos: 0, totalPaginas: 0 } });
      }
      return ruta.fulfill({ json: [] });
    },
  );
  await page.route(
    (url) => url.pathname.startsWith("/api/asignaciones-temporales"),
    async (ruta) => {
      const peticion = ruta.request();
      peticiones.push(peticion);
      const url = new URL(peticion.url());
      if (peticion.method() === "GET") {
        return ruta.fulfill({ json: coberturas.filter((c) => c.fechaCancelacion === null) });
      }
      if (peticion.method() === "POST") {
        const enviado = peticion.postDataJSON() as { idUsuario: number; idZona: number; desde: string; hasta: string; motivo: string };
        if (enviado.motivo.length < 10) {
          return ruta.fulfill({
            status: 400,
            json: { timestamp: "", status: 400, mensaje: "debe tener al menos 10 caracteres", detalles: ["motivo: debe tener al menos 10 caracteres"] },
          });
        }
        const nueva: CoberturaSimulada = {
          idAsignacion: 9802,
          idUsuario: enviado.idUsuario,
          nombreVigilante: "Rosa Díaz E2E",
          idZonaBase: 9101,
          nombreZonaBase: "Zona Norte E2E",
          idZona: enviado.idZona,
          nombreZona: "Zona Sur E2E",
          desde: enviado.desde,
          hasta: enviado.hasta,
          motivo: enviado.motivo,
          estado: "PROGRAMADA",
          registradoPor: "Supervisor Ficticio E2E",
          fechaRegistro: new Date().toISOString(),
          fechaCancelacion: null,
        };
        coberturas.push(nueva);
        return ruta.fulfill({ status: 201, json: nueva });
      }
      // PATCH /api/asignaciones-temporales/{id}/cancelacion
      const id = Number(url.pathname.split("/")[3]);
      const cancelada = coberturas.find((c) => c.idAsignacion === id)!;
      cancelada.fechaCancelacion = new Date().toISOString();
      return ruta.fulfill({ json: { ...cancelada, estado: "CANCELADA" } });
    },
  );
  return peticiones;
}

test.describe("Coberturas temporales en la pantalla de la zona (Supervisor)", () => {
  usarSesion("supervisor");

  test("CP-161 el Supervisor ve, crea y cancela coberturas temporales de la zona", async ({ page }, testInfo) => {
    caso("CP-161");
    const peticiones = await simularZona(page);
    await page.goto("/despliegue/9102");
    await esperarPantalla(page, /\/despliegue\/9102$/);

    // Zona efectiva en el KPI y quién está fuera cubriendo otra zona
    await expect(page.getByText("1 en cobertura temporal")).toBeVisible();
    const base = page.getByRole("list", { name: "Vigilantes de la zona" });
    await expect(base.locator('li[data-vigilante="9901"]')).toContainText("Cubriendo Zona Norte E2E hasta");
    // Quién cubre esta zona
    const enCobertura = page.getByRole("list", { name: "Coberturas temporales de la zona" });
    await expect(enCobertura.locator('li[data-cobertura="9801"]')).toContainText("Carlos Soto E2E");
    await expect(enCobertura.locator('li[data-cobertura="9801"]')).toContainText("Vigente");
    await expect(enCobertura.locator('li[data-cobertura="9801"]')).toContainText("Zona asignada: Zona Norte E2E");
    await capturar(page, testInfo, "CP-161_coberturas_de_la_zona", { paginaCompleta: true });

    // Nueva cobertura: avisos bajo cada campo con las mismas reglas del backend y sin enviar nada
    await page.getByRole("button", { name: "Asignar cobertura temporal" }).click();
    const dialogo = page.getByRole("dialog");
    await expect(dialogo).toContainText("Zona: Zona Sur E2E");
    // Los avisos aparecen al salir de cada campo; con alguno visible el botón queda desactivado y explica por qué
    const asignar = dialogo.getByRole("button", { name: "Asignar cobertura" });
    for (const campo of ["#idUsuario", "#hasta"]) {
      await dialogo.locator(campo).focus();
      await dialogo.locator(campo).blur();
    }
    await dialogo.locator("#motivo").fill("Corto");
    await dialogo.locator("#motivo").blur();
    await expect(asignar).toBeDisabled();
    await expect(dialogo.locator("#motivo-cobertura")).toHaveText("Revisa el campo Vigilante: Elige un vigilante");
    await expect(dialogo.locator("#error-idUsuario")).toHaveText("Elige un vigilante");
    await expect(dialogo.locator("#error-hasta")).toHaveText("Este campo es obligatorio");
    await expect(dialogo.locator("#error-motivo")).toHaveText("Debe tener al menos 10 caracteres");
    await dialogo.locator("#hasta").fill(await valorLocal(page, -1));
    await expect(dialogo.locator("#error-hasta")).toHaveText("Debe ser posterior al inicio");
    await dialogo.locator("#hasta").fill(await valorLocal(page, 24 * 32));
    await expect(dialogo.locator("#error-hasta")).toHaveText("La cobertura no puede durar más de 31 días");
    await dialogo.locator("#desde").fill(await valorLocal(page, -1));
    await dialogo.locator("#desde").blur();
    await expect(dialogo.locator("#error-desde")).toHaveText("No puede estar en el pasado");
    await capturar(page, testInfo, "CP-161_validaciones_cobertura");
    expect(peticiones.filter((p) => p.method() === "POST")).toHaveLength(0);

    // Solo ofrece vigilantes activos de otras zonas (no a Luis, que es de esta zona)
    await dialogo.locator("#idUsuario").click();
    const opciones = page.getByRole("listbox", { name: "Vigilante" }).getByRole("option");
    await expect(opciones).toHaveCount(2);
    await opciones.filter({ hasText: "Díaz E2E, Rosa" }).click();
    const desde = await valorLocal(page, 24);
    const hasta = await valorLocal(page, 48);
    await dialogo.locator("#desde").fill(desde);
    await dialogo.locator("#hasta").fill(hasta);
    await dialogo.locator("#motivo").fill("Reemplazo ficticio por vacaciones E2E");
    await expect(dialogo.locator("[id^=error-]")).toHaveCount(0);
    await expect(dialogo.locator("#motivo-cobertura")).toHaveCount(0);
    await expect(asignar).toBeEnabled();
    await asignar.click();

    // POST con la zona de la pantalla, las fechas con offset y el motivo
    await expect(page.getByText(/Rosa Díaz E2E cubrirá Zona Sur E2E desde/)).toBeVisible();
    const post = peticiones.filter((p) => p.method() === "POST");
    expect(post).toHaveLength(1);
    const cuerpo = post[0].postDataJSON();
    expect(cuerpo).toMatchObject({ idUsuario: 9904, idZona: 9102, motivo: "Reemplazo ficticio por vacaciones E2E" });
    expect(cuerpo.desde).toBe(`${desde}:00-05:00`);
    expect(cuerpo.hasta).toBe(`${hasta}:00-05:00`);
    await expect(enCobertura.locator('li[data-cobertura="9802"]')).toContainText("Programada");

    // Cancelar con confirmación: PATCH, no DELETE
    await enCobertura.getByRole("button", { name: "Cancelar cobertura: Carlos Soto E2E" }).click();
    const confirmacion = page.getByRole("dialog");
    await expect(confirmacion).toContainText("¿Cancelar la cobertura de Carlos Soto E2E en Zona Sur E2E");
    await expect(confirmacion).toContainText("Desde ahora vuelve a Zona Norte E2E.");
    await capturar(page, testInfo, "CP-161_confirmar_cancelacion");
    await confirmacion.getByRole("button", { name: "Cancelar cobertura" }).click();
    await expect(page.getByText("Se canceló la cobertura de Carlos Soto E2E: vuelve a Zona Norte E2E.")).toBeVisible();
    const patch = peticiones.filter((p) => p.method() === "PATCH");
    expect(patch).toHaveLength(1);
    expect(new URL(patch[0].url()).pathname).toBe("/api/asignaciones-temporales/9801/cancelacion");
    expect(peticiones.filter((p) => p.method() === "DELETE")).toHaveLength(0);
    await expect(enCobertura.locator('li[data-cobertura="9801"]')).toHaveCount(0);
    await capturar(page, testInfo, "CP-161_cobertura_cancelada");
  });
});

test.describe("El Vigilante en cobertura temporal", () => {
  usarSesion("vigilante");
  test.use({ viewport: { width: 360, height: 740 }, isMobile: true, hasTouch: true });

  test("CP-162 el formulario muestra la zona que cubre y registra en ella", async ({ page }, testInfo) => {
    caso("CP-162");
    const cubierta = ZONAS[0];
    await page.route("**/api/catalogos/zonas", (r) => r.fulfill({ json: ZONAS }));
    // El usuario real de la sesión con zona asignada Sur y una cobertura vigente en la Norte (como GET /api/auth/yo)
    await page.route("**/api/auth/yo", async (ruta) => {
      const real = await ruta.fetch();
      await ruta.fulfill({
        response: real,
        json: {
          ...(await real.json()),
          idZona: ZONAS[1].idZona,
          cobertura: { idAsignacion: 9801, idZona: cubierta.idZona, nombreZona: cubierta.nombreZona, hasta: PASADO },
        },
      });
    });
    // Registro simulado: responde con lo enviado y no escribe en la base
    await page.route("**/api/incidencias", async (ruta) => {
      if (ruta.request().method() !== "POST") return ruta.fallback();
      const enviado = ruta.request().postDataJSON();
      await ruta.fulfill({
        status: 201,
        json: {
          idIncidencia: 999162,
          fechaHora: new Date().toISOString(),
          descripcion: enviado.descripcion,
          zona: ZONAS.find((z) => z.idZona === enviado.idZona) ?? cubierta,
          tipoEvento: { idTipoEvento: enviado.idTipoEvento, nombreTipoEvento: "Tipo de prueba", estadoActivo: true },
          nivelGravedad: { idNivelGravedad: enviado.idNivelGravedad, nombreNivel: "Nivel de prueba", orden: 1, estadoActivo: true },
          idUsuario: 0,
        },
      });
    });

    await page.goto("/incidencias/nueva");
    await esperarPantalla(page, /\/incidencias\/nueva$/);
    await expect(page.locator("#titulo-zona")).toHaveText("Zona que cubres");
    await expect(page.locator("[data-cobertura]")).toContainText("Cubres temporalmente: Zona Norte E2E hasta");
    await expect(page.locator("#idZona")).toContainText("Zona Norte E2E");
    await capturar(page, testInfo, "CP-162_formulario_en_cobertura");

    await page.getByRole("radiogroup", { name: "Tipo de evento" }).getByRole("radio").first().click();
    await page.getByRole("radiogroup", { name: "Nivel de gravedad" }).getByRole("radio").first().click();
    await page.locator("#descripcion").fill("Prueba simulada CP-162: no se guarda en la base de datos");
    const registro = page.waitForRequest((r) => r.url().endsWith("/api/incidencias") && r.method() === "POST");
    await ocultarIndicadorNext(page);
    await page.getByRole("button", { name: "Registrar incidencia" }).click();
    expect((await registro).postDataJSON().idZona, "la incidencia va a la zona cubierta").toBe(cubierta.idZona);
    await expect(page.getByRole("status").filter({ hasText: "Incidencia N.° 999162 registrada" })).toBeVisible();
  });
});
