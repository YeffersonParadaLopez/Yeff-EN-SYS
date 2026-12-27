import { randomBytes } from "node:crypto";
import { expect, test, type Locator, type Page } from "@playwright/test";

const button = (container: Page | Locator, name: string) =>
  container.getByRole("button", { name, exact: true });

async function enter(page: Page, username: string, password: string) {
  await page.goto("/");
  await page.getByLabel("Usuario", { exact: true }).fill(username);
  await page.getByLabel("Contraseña", { exact: true }).fill(password);
  await button(page, "Entrar").click();
  await expect(button(page, "Mi cuenta")).toBeVisible();
}

async function newClass(page: Page) {
  await enter(page, "profesor", process.env.YEFF_E2E_ADMIN!);
  const name = "Prueba " + randomBytes(5).toString("hex");
  const dialog = page.getByRole("dialog");
  await button(page, "Crear clase").click();
  await dialog.getByRole("textbox").fill(name);
  await button(dialog, "Crear clase").click();
  await expect(dialog).toBeHidden();
  await expect(
    page.getByLabel("Clase activa").locator("option:checked"),
  ).toHaveText(name);
  return name;
}

async function confirmAction(page: Page, action: Locator, question: RegExp) {
  const prompted = page.waitForEvent("dialog");
  const clicked = action.click();
  const prompt = await prompted;
  const message = prompt.message();
  await prompt.accept();
  await clicked;
  expect(message).toMatch(question);
}

test("El profesor edita versiones, duplica una sesión y alterna los bloques de una clase", async ({
  page,
}) => {
  const group = await newClass(page);
  const dialog = page.getByRole("dialog");
  await page.getByRole("button", { name: /^Sesiones/ }).click();
  await button(page, "Nueva sesión").click();
  await button(dialog, "Usar plantilla").click();
  await expect(dialog.getByLabel("Título")).toHaveValue(
    "Saludos y presentaciones",
  );
  await button(dialog, "Vista de alumno").click();
  await expect(
    dialog.getByText(/Las respuestas no crean intentos/),
  ).toBeVisible();
  await button(dialog, "Volver al editor").click();
  await button(dialog, "Guardar borrador").click();
  const entry = page.getByRole("article");
  await expect(entry).toContainText("Borrador");
  await button(entry, "Editar").click();
  await button(dialog, "Publicar sesión").click();
  await expect(entry).toContainText("Publicada · versión 1");
  await button(entry, "Editar").click();
  await dialog.getByLabel("Título").fill("Saludos actualizados");
  await button(dialog, "Guardar borrador").click();
  await expect(entry).toContainText("Cambios pendientes");
  await expect(entry).toContainText("Saludos y presentaciones");
  await button(entry, "Editar").click();
  await expect(dialog.getByLabel("Título")).toHaveValue("Saludos actualizados");
  await button(dialog, "Publicar sesión").click();
  await expect(entry).toContainText("Publicada · versión 2");
  await expect(entry).toContainText("Saludos actualizados");
  await button(entry, "Editar").click();
  const versions = dialog.getByLabel(/Historial/);
  await expect(versions.locator("option")).toHaveCount(3);
  await expect(versions.locator('option[value="1"]')).toContainText(
    "Saludos y presentaciones",
  );
  await button(dialog, "Cerrar").click();

  await button(page, "Crear bloque").click();
  await dialog.getByLabel("Nombre del bloque").fill("Prácticas de la tarde");
  await button(dialog, "Guardar").click();
  const blocks = page.getByLabel(/Bloque que estás editando/);
  await expect(blocks.locator("option")).toHaveCount(2);
  await button(entry, "Duplicar").click();
  await dialog
    .getByLabel(/Clase y bloque de destino/)
    .selectOption({ label: group + " · Prácticas de la tarde" });
  await button(dialog, "Duplicar sesión").click();
  await expect(dialog).toBeHidden();
  await blocks.selectOption("2");
  await expect(entry).toContainText("Borrador");
  await button(entry, "Editar").click();
  await dialog.getByLabel("Título").fill("Copia independiente");
  await button(dialog, "Publicar sesión").click();
  await expect(entry).toContainText("Copia independiente");
  await expect(entry).toContainText("Publicada · versión 1");
  await confirmAction(
    page,
    button(page, "Activar bloque"),
    /Activar este bloque/,
  );
  await expect(blocks.locator("option:checked")).toContainText("Activo");
  await confirmAction(page, button(entry, "Archivar"), /Ocultar esta sesión/);
  await expect(entry).toContainText("Archivada");
  await button(entry, "Restaurar").click();
  await expect(entry).toContainText("Publicada · versión 1");
  await blocks.selectOption("1");
  await expect(entry).toContainText("Saludos actualizados");
  await expect(entry).toContainText("Publicada · versión 2");
  await button(page, "Archivar bloque").click();
  await expect(blocks.locator("option:checked")).toContainText("Archivado");
  await button(page, "Restaurar bloque").click();
  await expect(button(page, "Activar bloque")).toBeVisible();
});

test("Una salida invalida solo el examen y el profesor resuelve una respuesta abierta", async ({
  page,
  browser,
  baseURL,
}) => {
  await newClass(page);
  const dialog = page.getByRole("dialog");
  const username = "demo_" + randomBytes(5).toString("hex");
  const password = randomBytes(20).toString("base64url");
  await button(page, "Agregar alumno").click();
  await dialog.getByLabel(/Nombre/).fill("Estudiante de prueba");
  await dialog.getByLabel(/^Usuario/).fill(username);
  await dialog.getByLabel("Contraseña inicial", { exact: true }).fill(password);
  await button(dialog, "Agregar alumno").click();
  await expect(dialog).toBeHidden();
  await page.getByRole("button", { name: /^Sesiones/ }).click();
  await button(page, "Nueva sesión").click();
  await dialog.getByLabel("Título").fill("Inglés cotidiano");
  await dialog.getByLabel("Tema", { exact: true }).fill("Saludos");
  await dialog
    .getByLabel("Consigna", { exact: true })
    .fill("Escribí hola en inglés.");
  await dialog.getByLabel(/^Respuestas válidas/).fill("Hello");
  await dialog
    .getByLabel("Explicación", { exact: true })
    .fill("Hello sirve para saludar.");
  await dialog.getByRole("button", { name: /^Evaluación/ }).click();
  await button(dialog, "Agregar pregunta").click();
  await dialog
    .getByRole("combobox", { name: "Tipo", exact: true })
    .selectOption("OPEN");
  await dialog.getByLabel("Tema", { exact: true }).fill("Saludos");
  await dialog
    .getByLabel("Consigna", { exact: true })
    .fill("Escribí un saludo informal.");
  await dialog.getByLabel(/^Respuestas válidas/).fill("Hi");
  await dialog
    .getByLabel("Explicación", { exact: true })
    .fill("Hi es un saludo informal.");
  await button(dialog, "Publicar sesión").click();
  await expect(page.getByRole("article")).toContainText("Inglés cotidiano");
  await button(page, "Revisión").click();
  const policy = page.getByRole("checkbox", { name: /Reiniciar el intento/ });
  await policy.click();
  await expect(policy).toBeChecked();

  const student = await browser.newPage({
    baseURL,
    viewport: { width: 390, height: 844 },
  });
  try {
    await enter(student, username, password);
    await confirmAction(student, button(student, "Practicar"), /Comenzar/);
    await student.getByRole("textbox").fill("hello");
    await button(student, "Comprobar").click();
    await expect(student.getByText("¡Correcto!")).toBeVisible();
    const back = "Volver a mis sesiones";
    await button(student.getByRole("article"), back).click();
    const first = student.waitForResponse(/\/lessons\/\d+\/start$/);
    await confirmAction(
      student,
      button(student, "Iniciar evaluación"),
      /Comenzar/,
    );
    const original = await (await first).json();
    await expect(
      student.getByText("Escribí un saludo informal."),
    ).toBeVisible();
    await confirmAction(student, button(student, back), /anular el intento/);
    await expect(
      student.getByRole("heading", { name: "Actividad interrumpida" }),
    ).toBeVisible();
    await button(student, back).click();
    const next = student.waitForResponse(/\/lessons\/\d+\/start$/);
    await confirmAction(
      student,
      button(student, "Iniciar evaluación"),
      /Comenzar/,
    );
    const replacement = await (await next).json();
    expect(replacement.attemptId).not.toBe(original.attemptId);
    expect(replacement.mode).toBe("EXAM");
    await student.getByRole("textbox").fill("Howdy");
    await button(student, "Entregar evaluación").click();
    await expect(
      student.getByRole("heading", { name: "Pendiente de revisión" }),
    ).toBeVisible();
    await button(student, back).click();
    await expect(
      student.getByText("Pendiente de revisión", { exact: true }),
    ).toBeVisible();
    await expect(button(student, "Iniciar evaluación")).toHaveCount(0);

    await page.reload();
    await expect(page.getByText("Howdy", { exact: true })).toBeVisible();
    await expect(page.getByText(/^Salida voluntaria/)).toBeVisible();
    await button(page, "Marcar revisada").click();
    await expect(page.getByText("Revisada", { exact: true })).toBeVisible();
    await button(page, "Aceptar y agregar variante").click();
    await expect(
      page.getByText("Sin respuestas abiertas pendientes."),
    ).toBeVisible();
    await student.reload();
    await expect(student.getByText("Aprobada", { exact: true })).toBeVisible();
    await expect(student.getByText("Resultados · 100 %")).toBeVisible();
    await page.getByRole("button", { name: /^Sesiones/ }).click();
    await expect(page.getByRole("article")).toContainText(
      "Publicada · versión 2",
    );
  } finally {
    await student.close();
  }
});

test("El profesor importa un banco y reparte la práctica en dos apartados consecutivos", async ({
  page,
  browser,
  baseURL,
}) => {
  await newClass(page);
  const dialog = page.getByRole("dialog");
  const username = "demo_" + randomBytes(5).toString("hex");
  const password = randomBytes(20).toString("base64url");
  await button(page, "Agregar alumno").click();
  await dialog.getByLabel(/Nombre/).fill("Estudiante de prueba");
  await dialog.getByLabel(/^Usuario/).fill(username);
  await dialog.getByLabel("Contraseña inicial", { exact: true }).fill(password);
  await button(dialog, "Agregar alumno").click();
  await expect(dialog).toBeHidden();
  await page.getByRole("button", { name: /^Sesiones/ }).click();
  await button(page, "Importar").click();
  const parts = ["Práctica guiada", "Integración"];
  const lesson = {
    title: "Dos apartados",
    questionsPerAttempt: 1,
    questions: parts.flatMap((section) =>
      ["A", "B"].map((k) => ({
        section,
        topic: "Saludos",
        prompt: section + " " + k + ". Saludá en inglés.",
        difficulty: 1,
        answers: ["Hello"],
        explanation: "Hello es un saludo.",
      })),
    ),
  };
  await dialog.getByLabel("Archivo de sesiones").setInputFiles({
    name: "ejemplo.json",
    mimeType: "application/json",
    buffer: Buffer.from(JSON.stringify([lesson])),
  });
  await button(dialog, "Guardar como borradores").click();
  const entry = page.getByRole("article");
  await expect(entry).toContainText("Dos apartados");
  await button(entry, "Editar").click();
  await dialog
    .getByRole("checkbox", { name: "Dividir la práctica por apartados" })
    .check();
  await button(dialog, "Publicar sesión").click();
  await expect(entry).toContainText("Publicada · versión 1");
  const student = await browser.newPage({ baseURL });
  try {
    await enter(student, username, password);
    for (const [index, part] of parts.entries()) {
      await expect(
        student.getByText("Apartado " + (index + 1) + " de 2 · " + part),
      ).toBeVisible();
      await button(student, "Practicar").click();
      await expect(
        student.getByRole("heading", { name: part, exact: true }),
      ).toBeVisible();
      await student.getByRole("textbox").fill("hello");
      await button(student, "Comprobar").click();
      await expect(student.getByText("¡Correcto!")).toBeVisible();
      await button(
        student.getByRole("article"),
        "Volver a mis sesiones",
      ).click();
      if (index === 0) {
        await expect(student.getByText(/Apartado 2 de 2/)).toBeVisible();
        await student.reload();
      }
    }
    await expect(button(student, "Iniciar evaluación")).toBeVisible();
  } finally {
    await student.close();
  }
});
