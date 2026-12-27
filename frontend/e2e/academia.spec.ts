import { randomBytes } from "node:crypto";
import { expect, test, type Page } from "@playwright/test";
import type { Attempt, Draft, Grade, Mode, Question } from "../src/domain";

const button = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true });

async function checkWidth(page: Page) {
  const overflow = await page.evaluate(async () => {
    await document.fonts.ready;
    return document.documentElement.scrollWidth - window.innerWidth;
  });
  expect(
    overflow,
    "La página no debe requerir desplazamiento horizontal",
  ).toBeLessThanOrEqual(0);
}

async function login(page: Page, username: string, password: string) {
  await page.goto("/");
  await expect(
    page.getByRole("heading", { name: "Iniciar sesión" }),
  ).toBeVisible();
  await checkWidth(page);
  await page.getByLabel("Usuario", { exact: true }).fill(username);
  await page.getByLabel("Contraseña", { exact: true }).fill(password);
  await button(page, "Entrar").click();
  await expect(button(page, "Mi cuenta")).toBeVisible();
}

async function logout(page: Page) {
  await button(page, "Mi cuenta").click();
  await button(page, "Cerrar sesión").click();
  await expect(
    page.getByRole("heading", { name: "Iniciar sesión" }),
  ).toBeVisible();
  expect((await page.request.get("/api/auth/me")).status()).toBe(401);
}

async function publish(teacher: Page, student: Page) {
  const suffix = randomBytes(4).toString("hex");
  const group = "Clase de prueba " + suffix;
  const username = "alumno_" + suffix;
  const display = "Alex " + suffix;
  const password = randomBytes(18).toString("base64url");
  const dialog = teacher.getByRole("dialog");
  await login(teacher, "profesor", process.env.YEFF_E2E_ADMIN!);
  await button(teacher, "Crear clase").click();
  await dialog.getByRole("textbox").fill(group);
  await dialog.getByRole("button", { name: "Crear clase" }).click();
  await expect(dialog).toBeHidden();
  await expect(
    teacher.getByRole("option", { name: group, exact: true }),
  ).toHaveJSProperty("selected", true);

  await button(teacher, "Agregar alumno").click();
  await dialog.getByLabel(/Nombre/).fill(display);
  await dialog.getByLabel(/^Usuario/).fill(username);
  await dialog.getByLabel("Contraseña inicial", { exact: true }).fill(password);
  await dialog.getByRole("button", { name: "Agregar alumno" }).click();
  await expect(teacher.getByText(display, { exact: true })).toBeVisible();

  await teacher.getByRole("button", { name: /^Sesiones/ }).click();
  await button(teacher, "Nueva sesión").click();
  const pending = teacher.waitForResponse("**/api/teacher/template");
  await button(teacher, "Usar plantilla").click();
  const template: Draft = await (await pending).json();
  expect(template.questionsPerAttempt).toBe(5);
  expect(template.questions).toHaveLength(10);
  await expect(dialog.getByLabel("Título")).toHaveValue(template.title);
  await button(teacher, "Publicar sesión").click();
  await expect(dialog).toBeHidden();
  await expect(
    teacher.getByText(template.title, { exact: true }),
  ).toBeVisible();
  await checkWidth(teacher);

  await login(student, username, password);
  await expect(
    student.getByText(template.title, { exact: true }),
  ).toBeVisible();
  expect((await student.request.get("/api/teacher/template")).status()).toBe(
    403,
  );
  await checkWidth(student);
  return { template, display };
}

// El navegador del profesor obtiene la clave a través de la plantilla del editor.
// El navegador del alumno recibe únicamente las consignas de su propio intento.
async function start(page: Page, action: string, mode: Mode, template: Draft) {
  const pending = page.waitForResponse(/\/api\/student\/lessons\/\d+\/start$/);
  await button(page, action).click();
  const response = await pending;
  expect(response.status()).toBe(200);
  const attempt: Attempt = await response.json();
  expect(attempt.mode).toBe(mode);
  const ids = new Set(attempt.questions.map((q) => q.id));
  expect(ids.size).toBe(attempt.questions.length);
  const selected = attempt.questions.map((q) => {
    expect(Object.keys(q).sort()).toEqual(["id", "options", "prompt", "section", "type"]);
    const source = template.questions.find((item) => item.prompt === q.prompt);
    if (!source)
      throw Error("La consigna no pertenece a la plantilla publicada");
    return source;
  });
  return { selected, attemptId: attempt.attemptId };
}

async function practice(
  page: Page,
  questions: Question[],
  askForReview = false,
) {
  for (const [i, q] of questions.entries()) {
    await expect(page.getByText(q.prompt, { exact: true })).toBeVisible();
    await checkWidth(page);
    const variant = q.answers.at(-1)!;
    await page.getByRole("textbox").fill(variant.toUpperCase());
    await button(page, "Comprobar").click();
    await expect(page.getByText("¡Correcto!", { exact: true })).toBeVisible();
    await expect(page.getByText(q.explanation, { exact: true })).toBeVisible();
    if (i === 0 && askForReview) {
      const requested = page.waitForResponse(/\/questions\/\d+\/review$/);
      await button(page, "Pedir repaso en clase").click();
      expect((await requested).status()).toBe(204);
      await expect(button(page, "Repaso solicitado")).toBeDisabled();
      await expect(page.getByText(q.prompt, { exact: true })).toBeVisible();
    }
    const name =
      i === questions.length - 1 ? "Volver a mis sesiones" : "Siguiente";
    await page
      .getByRole("article")
      .getByRole("button", { name, exact: true })
      .click();
  }
}

async function submit(
  page: Page,
  attemptId: number,
  questions: Question[],
  hits: 3 | 4,
) {
  expect(questions).toHaveLength(5);
  for (const [i, q] of questions.entries()) {
    await expect(page.getByText(q.prompt, { exact: true })).toBeVisible();
    await page
      .getByRole("article")
      .filter({ hasText: q.prompt })
      .getByRole("textbox")
      .fill(i < hits ? q.answers[0] : "Respuesta de prueba");
    await expect(page.getByText(q.explanation, { exact: true })).toHaveCount(0);
  }
  await checkWidth(page);
  const pending = page.waitForResponse(
    "**/api/student/attempts/" + attemptId + "/submit",
  );
  await button(page, "Entregar evaluación").click();
  const grade: Grade = await (await pending).json();
  expect(grade).toMatchObject({
    attemptId,
    correct: hits,
    total: 5,
    passed: hits === 4,
  });
  await expect(
    page.getByRole("heading", {
      name: hits === 4 ? "¡Sesión aprobada!" : "Refuerzo pendiente",
    }),
  ).toBeVisible();
  await expect(
    page.getByRole("heading", {
      name: hits * 20 + " % · " + hits + " de 5 correctas",
    }),
  ).toBeVisible();
  await expect(
    page.getByText(questions[4].explanation, { exact: true }),
  ).toBeVisible();
  await checkWidth(page);
  await button(page, "Volver a mis sesiones").click();
}

async function verifyTeacher(
  teacher: Page,
  display: string,
  topic: string,
  retry: boolean,
) {
  await teacher.reload();
  await teacher.getByRole("button", { name: /^Alumnos/ }).click();
  const profile = teacher.getByRole("button").filter({ hasText: display });
  await expect(profile).toContainText("1/30 · 3 %");
  await expect(profile).toContainText("80 % · Aprobada");
  await profile.click();

  const dialog = teacher.getByRole("dialog", { name: display });
  await expect(dialog.getByText("4 de 5 correctas")).toHaveCount(1);
  await expect(dialog.getByText("3 de 5 correctas")).toHaveCount(retry ? 1 : 0);
  await expect(dialog.getByText("80 % · Aprobada")).toBeVisible();
  await button(teacher, "Cerrar").click();
  await teacher.getByRole("button", { name: /^Repasos/ }).click();
  await expect(
    teacher.getByRole("heading", { name: topic + " · 1", exact: true }),
  ).toBeVisible();
  await expect(teacher.getByText(display, { exact: true })).toBeVisible();
  await button(teacher, "Marcar atendida").click();
  await expect(
    teacher.getByText("No hay solicitudes pendientes."),
  ).toBeVisible();
}

for (const retry of [false, true]) {
  const title = retry
    ? "El 60 % obliga a reforzar los dos temas fallados antes de volver a evaluar"
    : "El 80 % exacto aprueba la sesión y conserva el pedido de repaso";

  test(title, async ({ page: teacher, browser, baseURL }) => {
    const mobile = await browser.newContext({
      baseURL,
      locale: "es-HN",
      viewport: { width: 390, height: 844 },
      isMobile: true,
      hasTouch: true,
    });
    try {
      const student = await mobile.newPage();
      const { template, display } = await publish(teacher, student);
      const first = await start(student, "Practicar", "PRACTICE", template);
      expect(first.selected).toHaveLength(5);
      await practice(student, first.selected, true);
      const exam = await start(student, "Iniciar evaluación", "EXAM", template);
      // La plantilla tiene diez preguntas. En dos tandas de cinco deben salir todas.
      const prompts = [...first.selected, ...exam.selected].map(
        (q) => q.prompt,
      );
      expect(new Set(prompts).size).toBe(10);
      await submit(student, exam.attemptId, exam.selected, retry ? 3 : 4);
      if (retry) {
        await expect(
          student.getByText("Refuerzo obligatorio", { exact: true }),
        ).toBeVisible();
        await expect(button(student, "Iniciar evaluación")).toHaveCount(0);
        const extra = await start(
          student,
          "Iniciar refuerzo",
          "REINFORCEMENT",
          template,
        );
        const topics = (items: Question[]) => items.map((q) => q.topic).sort();
        expect(topics(extra.selected)).toEqual(topics(exam.selected.slice(3)));
        await practice(student, extra.selected);
        const second = await start(
          student,
          "Iniciar evaluación",
          "EXAM",
          template,
        );
        expect(second.attemptId).not.toBe(exam.attemptId);
        await submit(student, second.attemptId, second.selected, 4);
      }
      await expect(
        student.getByText("1 de 30 sesiones aprobadas"),
      ).toBeVisible();
      await student.reload();
      await student.getByText("Resultados · 80 %", { exact: true }).click();
      await expect(student.getByText("80 % · Aprobada")).toBeVisible();
      await expect(button(student, "Iniciar evaluación")).toHaveCount(0);
      await checkWidth(student);
      await verifyTeacher(teacher, display, first.selected[0].topic, retry);
      await logout(student);
      await logout(teacher);
    } finally {
      await mobile.close();
    }
  });
}
