// Pantalla "Roles y permisos" (/roles-permisos): matriz informativa de lo que puede hacer cada rol, solo para el
// Administrador. No llama a la API (los datos están en src/lib/permisos.ts), así que no escribe en la base. Que la
// API aplique de verdad cada permiso lo prueban los tests de controller del backend y los casos de cada RF.

import { expect, test, type Page } from "@playwright/test";
import { capturar, capturarAlFallar, caso, esperarPantalla, usarSesion } from "./ayudas";

capturarAlFallar();

const RUTA = "/roles-permisos";

const MODULOS = [
  "Registrar incidencias",
  "Mis incidencias",
  "Historial",
  "Dashboard y despliegue",
  "Reportes",
  "Gestión de casos",
  "Reasignar zonas",
  "Usuarios",
  "Contraseñas",
  "Catálogos",
  "Auditoría",
];

/** Celda de la tabla (desde `sm`) de una acción para un rol: 0 Administrador, 1 Supervisor, 2 Vigilante. */
function celda(page: Page, modulo: string, accion: string, columna: number) {
  return page
    .getByRole("table", { name: `Permisos de ${modulo}` })
    .getByRole("row")
    .filter({ has: page.getByRole("rowheader", { name: new RegExp(`^${accion}`) }) })
    .getByRole("cell")
    .nth(columna);
}

test.describe("Roles y permisos (Administrador)", () => {
  usarSesion("admin");

  test("CP-133 el Administrador ve la matriz de roles y permisos desde el menú", async ({ page }, testInfo) => {
    caso("CP-133");
    await page.goto("/dashboard");
    await esperarPantalla(page, /\/dashboard$/);

    const lateral = page.getByRole("complementary", { name: "Menú lateral" });
    await lateral.getByRole("link", { name: "Roles y permisos", exact: true }).click();
    await esperarPantalla(page, /\/roles-permisos$/);
    await expect(lateral.getByRole("link", { name: "Roles y permisos", exact: true })).toHaveAttribute("aria-current", "page");
    await expect(page.getByRole("heading", { name: "Roles y permisos", level: 1 })).toBeVisible();
    await expect(page.getByText("Solo informativo: la API aplica estos permisos en cada petición.")).toBeVisible();

    for (const modulo of MODULOS) {
      await expect(page.getByRole("heading", { name: modulo, exact: true, level: 2 })).toBeVisible();
    }
    const encabezados = page.getByRole("table", { name: "Permisos de Usuarios" }).getByRole("columnheader");
    await expect(encabezados).toHaveText(["Acción", "Administrador", "Supervisor", "Vigilante"]);

    await expect(celda(page, "Registrar incidencias", "Registrar incidencia", 1)).toHaveText("No");
    await expect(celda(page, "Registrar incidencias", "Registrar incidencia", 2)).toContainText("Con condición");
    await expect(celda(page, "Registrar incidencias", "Registrar incidencia", 2)).toContainText("Solo en su zona asignada");
    await expect(celda(page, "Reasignar zonas", "Mover un Vigilante", 1)).toContainText("Con condición");
    await expect(celda(page, "Reasignar zonas", "Mover un Vigilante", 2)).toHaveText("No");
    await expect(celda(page, "Mis incidencias", "Ver las incidencias", 2)).toHaveText("Sí");
    await expect(celda(page, "Auditoría", "Consultar", 1)).toHaveText("No");
    // Gestión de casos (RF-10): ya existe, así que ninguna celda ni la leyenda dicen "Planificado"
    await expect(celda(page, "Gestión de casos", "Ver el detalle", 0)).toHaveText("Sí");
    await expect(celda(page, "Gestión de casos", "Ver el detalle", 2)).toContainText("Solo las que registró");
    await expect(celda(page, "Gestión de casos", "Cambiar el estado", 1)).toContainText("Con condición");
    await expect(celda(page, "Gestión de casos", "Cambiar el estado", 2)).toHaveText("No");
    await expect(page.getByText("Planificado", { exact: true })).toHaveCount(0);
    await capturar(page, testInfo, "CP-133_matriz_roles", { paginaCompleta: true });

    // A 360 px: tarjetas por módulo, sin tabla ni desplazamiento horizontal
    await page.setViewportSize({ width: 360, height: 740 });
    await expect(page.getByRole("table", { name: "Permisos de Usuarios" })).toBeHidden();
    await expect(page.getByRole("list", { name: "Permisos de Usuarios" })).toBeVisible();
    const anchos = await page.evaluate(() => ({ documento: document.documentElement.scrollWidth, ventana: window.innerWidth }));
    expect(anchos.documento, "sin desplazamiento horizontal").toBeLessThanOrEqual(anchos.ventana);
    await capturar(page, testInfo, "CP-133_matriz_roles_360");
  });
});

test.describe("Roles y permisos: Supervisor sin acceso", () => {
  usarSesion("supervisor");

  test("CP-134 el Supervisor no ve la opción y vuelve al dashboard", async ({ page }, testInfo) => {
    caso("CP-134");
    await page.goto(RUTA);
    await esperarPantalla(page, /\/dashboard$/);
    await expect(page.getByRole("link", { name: "Roles y permisos", exact: true })).toHaveCount(0);
    await expect(page.getByRole("heading", { name: "Roles y permisos", level: 1 })).toHaveCount(0);
    await capturar(page, testInfo, "CP-134_supervisor_sin_roles");
  });
});

test.describe("Roles y permisos: Vigilante sin acceso", () => {
  usarSesion("vigilante");

  test("CP-134 el Vigilante no ve la opción y vuelve a su formulario", async ({ page }) => {
    caso("CP-134");
    await page.goto(RUTA);
    await esperarPantalla(page, /\/incidencias\/nueva$/);
    await expect(page.getByRole("link", { name: "Roles y permisos", exact: true })).toHaveCount(0);
    await expect(page.getByRole("heading", { name: "Roles y permisos", level: 1 })).toHaveCount(0);
  });
});
