import { createHash, randomBytes } from "node:crypto";
import { expect, test, type APIRequestContext } from "@playwright/test";
import type { Attempt, Group, Draft } from "../src/domain";
async function send(
  client: APIRequestContext,
  url: string,
  data: object = {},
  expected?: number,
) {
  const csrf = await (await client.get("/api/auth/csrf")).json();
  const headers = {
    [csrf.headerName]: csrf.token,
    "Content-Type": Buffer.isBuffer(data)
      ? "application/octet-stream"
      : "application/json",
  };
  const res = await client.post("/api/" + url, { data, headers });
  if (expected !== undefined) expect(res.status(), url).toBe(expected);
  else expect(res.ok(), url + " HTTP " + res.status()).toBeTruthy();
  return res.ok() && res.status() !== 204 ? await res.json() : undefined;
}
test("El video local se reanuda, requiere inscripción y genera reportes independientes de la nota", async ({
  request: teacher,
  playwright,
  baseURL,
}) => {
  const client = () => playwright.request.newContext({ baseURL });
  const student = await client(),
    stranger = await client();
  try {
    const id = randomBytes(4).toString("hex");
    const credentials = {
      username: "s_" + id,
      password: randomBytes(20).toString("hex"),
    };
    await send(teacher, "auth/login", {
      username: "profesor",
      password: process.env.YEFF_E2E_ADMIN,
    });
    await send(teacher, "teacher/groups", { name: id });
    const group = async () =>
      (
        (await (await teacher.get("/api/teacher/groups")).json()) as Group[]
      ).find((g) => g.name === id)!;
    const path = "teacher/groups/" + (await group()).id;
    await send(teacher, path + "/students", {
      ...credentials,
      displayName: "Alumno de prueba",
    });
    const draft: Draft = await (
      await teacher.get("/api/teacher/template")
    ).json();
    await send(teacher, path + "/lessons", draft);
    const lesson = (await group()).lessons[0].id;
    const teacherVideo = "teacher/lessons/" + lesson + "/video";
    const studentPath = "student/lessons/" + lesson;
    const studentVideo = "/api/" + studentPath + "/video";
    const bytes = Buffer.from(
      "000000186674797069736f6d0000020069736f6d69736f32617663316d703431",
      "hex",
    );
    const file = {
      name: "ejemplo.mp4",
      size: bytes.length,
      fingerprint: createHash("sha256").update(bytes).digest("hex"),
    };
    const ticket = await send(teacher, teacherVideo + "/init", file);
    const root = teacherVideo + "/" + ticket.id;
    const part = root + "/part?offset=";
    await send(teacher, part + 0, Buffer.alloc(16), 400);
    await send(teacher, part + 0, bytes.subarray(0, 16));
    await send(teacher, part + 0, bytes.subarray(0, 16), 409);
    const resumed = await send(teacher, teacherVideo + "/init", file);
    expect(resumed).toMatchObject({ offset: 16, id: ticket.id });
    await send(teacher, root + "/publish", {}, 409);
    await send(teacher, part + 16, bytes.subarray(16));
    await send(student, "auth/login", credentials);
    expect(await (await student.get(studentVideo)).json()).toEqual([]);
    await send(teacher, root + "/publish");
    const [video] = await (await student.get(studentVideo)).json();
    expect(video.watched).toBe(false);
    expect((await stranger.get(video.url)).status()).toBe(401);
    expect((await student.get("/api/" + root + "/file")).status()).toBe(403);
    const range = await student.get(video.url, {
      headers: { Range: "bytes=4-7" },
    });
    expect(range.status()).toBe(206);
    expect((await range.body()).toString()).toEqual("ftyp");
    await send(student, studentPath + "/start", {}, 409);
    await send(student, studentPath + "/video/" + video.id + "/watched");
    const practice: Attempt = await send(student, studentPath + "/start");
    const url = "student/attempts/" + practice.attemptId;
    await send(student, url + "/study");
    const solved = (p: string) =>
      draft.questions.find((q) => q.prompt === p)!.answers[0];
    for (const q of practice.questions)
      await send(student, url + "/answer", {
        questionId: q.id,
        answer: solved(q.prompt),
      });
    const exam: Attempt = await send(student, studentPath + "/start");
    const examPath = "student/attempts/" + exam.attemptId;
    const answers = exam.questions.map((q, i) => ({
      questionId: q.id,
      answer: i === 0 ? "equivocada" : solved(q.prompt),
    }));
    const corrections = "/api/" + examPath + "/feedback";
    expect((await student.get(corrections)).status()).toBe(404);
    await send(student, examPath + "/submit", { answers });
    const results = await (await student.get(corrections)).json();
    expect(results).toHaveLength(5);
    expect(results[0]).toMatchObject({
      correct: false,
      expected: solved(exam.questions[0].prompt),
      response: "equivocada",
    });
    expect(results[1].expected).toBe("");
    await send(
      student,
      examPath + "/questions/" + answers[0].questionId + "/review",
    );
    const report = path + "/blocks/1/report";
    const plan = {
      errorWeight: 70,
      requestWeight: 30,
      text: "Practicar la pregunta más difícil",
    };
    const written = {
      studentId: (await group()).students[0].id,
      title: "Examen mensual",
      grade: 79.99,
    };
    await send(teacher, report + "/plan", plan);
    await send(
      teacher,
      report + "/written",
      { ...written, grade: 100.01 },
      400,
    );
    await send(teacher, report + "/written", written);
    expect((await student.get("/api/" + report)).status()).toBe(403);
    const result = await (await teacher.get("/api/" + report)).json();
    expect(result.plan).toEqual(plan);
    expect(result.written[0]).toMatchObject(written);
    expect(result.exams).toHaveLength(1);
    expect(result.exams[0]).toMatchObject({ correct: 4, total: 5 });
    expect(result.topics).toContainEqual(
      expect.objectContaining({
        errors: 1,
        firstErrors: 1,
        requests: 1,
        combined: 1,
      }),
    );
    await send(teacher, path + "/blocks", { title: "Nuevo bloque" });
    await send(teacher, path + "/blocks/2/activate");
    expect((await student.get(video.url)).status()).toBe(404);
    expect((await student.get(corrections)).status()).toBe(404);
  } finally {
    await student.dispose();
    await stranger.dispose();
  }
});
