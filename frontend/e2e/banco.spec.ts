import { createCipheriv, randomBytes } from "node:crypto";
import { gzipSync } from "node:zlib";
import { expect, test, type BrowserContext, type Page } from "@playwright/test";

async function login(page: Page) {
  await page.goto("/");
  await page.getByLabel("Usuario", { exact: true }).fill("profesor");
  await page
    .getByLabel("Contraseña", { exact: true })
    .fill(process.env.YEFF_E2E_ADMIN!);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.getByRole("button", { name: "Mi cuenta" })).toBeVisible();
}

test("El profesor importa 30 borradores con una clave local y vuelve a consultarlos desde otro navegador", async ({
  page,
  browser,
  baseURL,
}) => {
  const lessons = Array.from({ length: 30 }, (_, i) => ({
    title: "Sesión ficticia " + (i + 1),
    questionsPerAttempt: 1,
    questions: [
      {
        topic: "Prueba",
        prompt: "Escribí el número " + (i + 1) + ".",
        answers: [String(i + 1)],
        explanation: "Usá cifras.",
        difficulty: 1,
      },
    ],
  }));
  const key = randomBytes(32);
  const otherKey = randomBytes(32);
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", key, iv);
  const input = gzipSync(Buffer.from(JSON.stringify(lessons)));
  const encrypted = Buffer.concat([
    iv,
    cipher.update(input),
    cipher.final(),
    cipher.getAuthTag(),
  ]).toString("base64");

  // El navegador recibe solo un banco sintético. Los fallos no imprimen claves ni cabeceras.
  const markers = [key, otherKey].flatMap((bytes) => [
    bytes,
    Buffer.from(bytes.toString("base64url")),
    Buffer.from(bytes.toString("base64")),
    Buffer.from(bytes.toString("hex")),
  ]);
  const origin = new URL(baseURL!).origin;
  let leaked = false;
  let downloads = 0;
  let imports = 0;
  async function watch(context: BrowserContext) {
    await context.route("**/*", async (route) => {
      const request = route.request();
      const url = new URL(request.url());
      const parts = [
        Buffer.from(request.url()),
        Buffer.from(JSON.stringify(await request.allHeaders())),
        request.postDataBuffer() ?? Buffer.alloc(0),
      ];
      if (
        markers.some((marker) => parts.some((part) => part.includes(marker)))
      ) {
        leaked = true;
        return route.abort();
      }
      if (url.origin !== origin) return route.abort();
      if (url.pathname.endsWith("/banco-1.enc")) {
        expect(request.method()).toBe("GET");
        downloads++;
        return route.fulfill({
          status: 200,
          contentType: "text/plain",
          body: encrypted,
        });
      }
      if (url.pathname.endsWith("/import") && request.method() === "POST")
        imports++;
      return route.continue();
    });
  }

  await watch(page.context());
  await login(page);
  const group = "Banco de prueba " + randomBytes(5).toString("hex");
  const dialog = page.getByRole("dialog");
  await page.getByRole("button", { name: "Crear clase", exact: true }).click();
  await dialog.getByRole("textbox").fill(group);
  await dialog.getByRole("button", { name: "Crear clase" }).click();
  await expect(
    page.getByLabel("Clase activa").locator("option:checked"),
  ).toHaveText(group);
  await page.getByRole("button", { name: /^Sesiones/ }).click();
  await page.getByRole("button", { name: "Importar", exact: true }).click();
  const picker = dialog.getByLabel("Clave privada del bloque 1", {
    exact: true,
  });
  const save = dialog.getByRole("button", { name: "Guardar como borradores" });
  const file = (name: string, bytes: Buffer) => ({
    name,
    mimeType: "text/plain",
    buffer: Buffer.from(bytes.toString("base64url") + "\n"),
  });
  await picker.setInputFiles(file("otra.txt", otherKey));
  await expect(dialog.getByText(/clave no corresponde/i)).toBeVisible();
  await expect(save).toBeDisabled();
  expect(imports).toBe(0);
  expect(leaked).toBe(false);

  await picker.setInputFiles(file("prueba.key", key));
  const summary = dialog.getByText("30 sesiones listas para revisar", {
    exact: true,
  });
  await expect(summary).toBeVisible();
  await summary.click();
  await expect(dialog.getByRole("listitem")).toHaveText(
    lessons.map((l) => l.title),
  );
  await expect(
    dialog.getByRole("checkbox", { name: "Publicar al importar" }),
  ).not.toBeChecked();
  await save.click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole("article")).toHaveCount(30);
  expect(downloads).toBeGreaterThan(0);
  expect(imports).toBe(1);
  expect(leaked).toBe(false);
  const before = downloads;
  await page.getByRole("button", { name: "Mi cuenta" }).click();
  await page.getByRole("button", { name: "Cerrar sesión" }).click();
  await expect(
    page.getByRole("heading", { name: "Iniciar sesión" }),
  ).toBeVisible();

  const fresh = await browser.newContext({ baseURL, serviceWorkers: "block" });
  try {
    await watch(fresh);
    const next = await fresh.newPage();
    await login(next);
    await next.getByLabel("Clase activa").selectOption({ label: group });
    await next.getByRole("button", { name: /^Sesiones/ }).click();
    const catalog = next.getByRole("article");
    await expect(catalog).toHaveCount(30);
    await expect(catalog.getByRole("heading")).toHaveText(
      lessons.map((l) => l.title),
    );
    await expect(catalog.getByText("Borrador", { exact: true })).toHaveCount(
      30,
    );
    // Se puede reutilizar un bloque ya desbloqueado sin volver a pedir el archivo.
    const copy = "Otro grupo " + randomBytes(4).toString("hex");
    const form = next.getByRole("dialog");
    await next
      .getByRole("button", { name: "Crear clase", exact: true })
      .click();
    await form.getByRole("textbox").fill(copy);
    await form.getByRole("button", { name: "Crear clase" }).click();
    await expect(
      next.getByLabel("Clase activa").locator("option:checked"),
    ).toHaveText(copy);
    await next.getByRole("button", { name: /^Sesiones/ }).click();
    await next.getByRole("button", { name: "Importar", exact: true }).click();
    await form.getByText("Copiar desde otro bloque").click();
    await form
      .getByLabel("Bloque de origen")
      .selectOption({ label: group + " · Bloque 1" });
    await expect(
      form.getByText("30 sesiones listas para revisar", { exact: true }),
    ).toBeVisible();
    await form.getByRole("button", { name: "Guardar como borradores" }).click();
    await expect(form).toBeHidden();
    await expect(catalog).toHaveCount(30);
    expect(downloads).toBe(before);
    expect(imports).toBe(2);
    expect(leaked).toBe(false);
  } finally {
    await fresh.close();
  }
});
