import { Player, type Clip } from "./Video";
import { PromptField } from "./PromptField";
import { useGuard, resumeExit, type Csrf } from "./ActivityGuard";
import { useEffect, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  LockKeyhole,
  MessageCircleQuestion,
} from "lucide-react";
import { get, post, useList, useTask } from "./api";
import { Empty, ErrorText, Modal, Reload, Score } from "./ui";
import {
  percent,
  type Attempt,
  type Correction,
  type Feedback,
  type Grade,
  type StudentLesson,
} from "./domain";

const labels = {
  REVIEW_PENDING: "Pendiente de revisión",
  PRACTICE: "Práctica",
  EXAM: "Evaluación",
  REINFORCEMENT: "Refuerzo obligatorio",
  PASSED: "Aprobada",
};
const starts = {
  PRACTICE: "Practicar",
  EXAM: "Iniciar evaluación",
  REINFORCEMENT: "Iniciar refuerzo",
};
const back = "Volver a mis sesiones";
type Current = { lesson: StudentLesson; attempt: Attempt; csrf: Csrf };

type GradedItem = Feedback & {
  questionId: number;
  prompt: string;
  response: string;
};
export function Learner({
  lockAccount,
}: { lockAccount?: (value: boolean) => void } = {}) {
  const [history, showHistory] = useState<{
    attemptId: number;
    items: GradedItem[];
  }>();
  async function inspect(attemptId: number) {
    const items = await get<GradedItem[]>(
      "student/attempts/" + attemptId + "/feedback",
    );
    showHistory({ attemptId, items });
  }
  const { items, error, loading, refresh } =
    useList<StudentLesson>("student/lessons");
  const [current, setCurrent] = useState<Current>();
  const task = useTask();
  const blocks = useList<{
    groupId: number;
    groupName: string;
    number: number;
    title: string;
    active: boolean;
  }>("student/blocks");
  const [watch, openVideo] = useState<{
    lesson: StudentLesson;
    clip: Clip;
    replay: boolean;
  }>();
  async function begin(l: StudentLesson) {
    if (
      l.enforceExit &&
      !confirm(
        "Si salís, minimizás o cambiás de pestaña se reinicia solo esta actividad. Una desconexión por sí sola no anula el intento. ¿Comenzar?",
      )
    )
      return;
    await resumeExit();
    const csrf = await get<Csrf>("auth/csrf");
    const attempt = await post<Attempt>("student/lessons/" + l.id + "/start");
    lockAccount?.(attempt.enforceExit);
    setCurrent({ lesson: l, attempt, csrf });
    window.scrollTo(0, 0);
  }
  async function start(l: StudentLesson, replay = false) {
    const clips = await get<Clip[]>("student/lessons/" + l.id + "/video");
    if (clips[0] && (replay || !clips[0].watched))
      openVideo({ lesson: l, clip: clips[0], replay });
    else if (!replay) await begin(l);
    else openVideo({ lesson: l, clip: clips[0], replay });
  }
  function home() {
    lockAccount?.(false);
    setCurrent(undefined);
    refresh();
    window.scrollTo(0, 0);
  }
  if (current) return <Activity {...current} home={home} />;
  return (
    <>
      <div className="heading">
        <h1>Mis sesiones</h1>
        <Reload
          refresh={() => {
            refresh();
            blocks.refresh();
          }}
          loading={loading}
        />
      </div>
      <ErrorText error={error || task.error || blocks.error} />
      {blocks.items && blocks.items.length > 0 && (
        <details className="block-menu">
          <summary>Mis bloques · {blocks.items.length}</summary>
          {blocks.items.map((b) => (
            <div key={b.groupId + "-" + b.number} className="row spread">
              <span>
                {b.groupName} · {b.title}
              </span>
              <span className={"pill " + (b.active ? "green" : "")}>
                {b.active ? "Habilitado" : "Bloqueado"}
              </span>
            </div>
          ))}
        </details>
      )}
      {history && (
        <Modal
          title="Revisión del intento"
          close={() => showHistory(undefined)}
          wide
        >
          <div className="stack">
            {history.items.map((q) => (
              <article className="card" key={q.questionId}>
                <h3>{q.prompt}</h3>
                <p>Tu respuesta fue «{q.response}».</p>
                <Explanation feedback={q} />
                <Review attempt={history.attemptId} id={q.questionId} />
              </article>
            ))}
          </div>
        </Modal>
      )}
      {watch && (
        <Modal
          title={watch.lesson.title}
          wide
          busy={task.busy}
          close={() => openVideo(undefined)}
        >
          <div className="stack">
            {watch.clip ? (
              <>
                <Player clip={watch.clip} />
                <p>
                  Mirá el video y confirmá cuando terminés. Esta confirmación se
                  guarda con tu cuenta.
                </p>
                {!watch.replay && (
                  <button
                    disabled={task.busy}
                    onClick={() =>
                      task.run(async () => {
                        await post(
                          "student/lessons/" +
                            watch.lesson.id +
                            "/video/" +
                            watch.clip.id +
                            "/watched",
                        );
                        openVideo(undefined);
                        await begin(watch.lesson);
                      })
                    }
                  >
                    Ya vi el video · Continuar
                  </button>
                )}
              </>
            ) : (
              <p>Tu profesor aún no agregó un video para esta sesión.</p>
            )}
            <ErrorText error={task.error} />
          </div>
        </Modal>
      )}
      {!items && !error && <p role="status">Cargando sesiones…</p>}
      {items && !items.length && (
        <section className="card">
          <Empty
            title="Todavía no tenés sesiones"
            body="Cuando tu profesor publique la primera, la vas a encontrar acá."
          />
        </section>
      )}
      {items &&
        Array.from(new Set(items.map((l) => l.groupId))).map((id) => {
          const group = items.filter((l) => l.groupId === id);
          const name = group[0].groupName;
          const count = group.filter((l) => l.status === "PASSED").length;
          return (
            <section key={id}>
              <div className="banner">
                <div>
                  <span>{name}</span>
                  <h2>
                    {blocks.items?.find((b) => b.groupId === id && b.active)
                      ?.title || "Bloque " + group[0].blockNo}
                  </h2>
                  <p>{count} de 30 sesiones aprobadas</p>
                  <progress
                    aria-label="Sesiones aprobadas"
                    max={30}
                    value={count}
                  />
                </div>
                <img src="/plane.svg" alt="" />
              </div>
              <div className="grid">
                {Array.from({ length: 30 }, (_, i) => {
                  const l = group.find((lesson) => lesson.position === i + 1);
                  if (!l)
                    return (
                      <div key={i} className="locked">
                        <LockKeyhole size={17} />
                        Sesión {String(i + 1).padStart(2, "0")} · Bloqueada
                      </div>
                    );
                  return (
                    <article className="card lesson" key={i}>
                      <div className="heading">
                        <span className="number">
                          Sesión {String(l.position).padStart(2, "0")}
                        </span>
                        <span
                          className={
                            "pill " +
                            (l.status === "PASSED"
                              ? "green"
                              : l.status === "REINFORCEMENT"
                                ? "amber"
                                : "")
                          }
                        >
                          {labels[l.status]}
                        </span>
                      </div>
                      <h2>{l.title}</h2>
                      <p>
                        {l.status === "REINFORCEMENT"
                          ? "Repasá los temas que fallaste para volver a evaluarte."
                          : l.status === "PRACTICE" && (l.sectionCount || 0) > 1
                            ? "Apartado " +
                              l.sectionIndex +
                              " de " +
                              l.sectionCount +
                              " · " +
                              l.sectionName
                            : l.status === "PASSED"
                              ? "Sesión completada"
                              : l.status === "REVIEW_PENDING"
                                ? "Tu profesor revisará las respuestas abiertas."
                                : l.questionCount + " preguntas por intento"}
                      </p>
                      <details className="lesson-info">
                        <summary>Indicaciones y video</summary>
                        <p>
                          {l.instructions ||
                            "Seguí las consignas de cada ejercicio."}
                        </p>
                        <p>
                          Tiempo orientativo ·{" "}
                          {Object.values(l.minutes).reduce((a, b) => a + b, 0)}{" "}
                          min
                        </p>
                        <button
                          className="secondary"
                          onClick={() => task.run(() => start(l, true))}
                        >
                          Ver video
                        </button>
                      </details>
                      {l.results.length > 0 && (
                        <details>
                          <summary>
                            Resultados · {percent(l.results.at(-1)!)}
                          </summary>
                          {l.results.map((r, index) => (
                            <div key={r.attemptId}>
                              <p>
                                Intento {index + 1} · {r.correct}/{r.total}{" "}
                                <Score result={r} />
                              </p>
                              <button
                                className="plain link"
                                disabled={task.busy}
                                onClick={() =>
                                  task.run(() => inspect(r.attemptId))
                                }
                              >
                                Ver correcciones
                              </button>
                            </div>
                          ))}
                        </details>
                      )}
                      {l.status === "REINFORCEMENT" && l.results.length > 0 && (
                        <button
                          className="secondary"
                          disabled={task.busy}
                          onClick={() =>
                            task.run(() => inspect(l.results.at(-1)!.attemptId))
                          }
                        >
                          Repasar mis errores
                        </button>
                      )}
                      {l.status !== "PASSED" &&
                        l.status !== "REVIEW_PENDING" && (
                          <button
                            disabled={task.busy || loading}
                            onClick={() => task.run(() => start(l))}
                          >
                            {starts[l.status]}
                            <ArrowRight size={18} />
                          </button>
                        )}
                    </article>
                  );
                })}
              </div>
            </section>
          );
        })}
    </>
  );
}

function Review({ attempt, id }: { attempt: number; id: number }) {
  const [sent, setSent] = useState(false);
  const task = useTask();
  return (
    <div>
      <button
        type="button"
        className="plain link"
        disabled={task.busy || sent}
        onClick={() =>
          task.run(async () => {
            await post(
              "student/attempts/" + attempt + "/questions/" + id + "/review",
            );
            setSent(true);
          })
        }
      >
        <MessageCircleQuestion size={18} />
        {sent ? "Repaso solicitado" : "Pedir repaso en clase"}
      </button>
      <ErrorText error={task.error} />
    </div>
  );
}

function Explanation({ feedback }: { feedback: Feedback }) {
  if (feedback.pending)
    return (
      <p className="notice">
        Tu profesor revisará esta respuesta antes de confirmar la nota.
      </p>
    );
  return (
    <div
      className={"notice " + (feedback.correct ? "good" : "bad")}
      role="status"
    >
      <div>
        <strong>
          {feedback.correct ? "¡Correcto!" : "Revisá tu respuesta"}
        </strong>
        {!feedback.correct && (
          <p>Una respuesta válida es «{feedback.expected}».</p>
        )}
        <p>{feedback.explanation}</p>
      </div>
    </div>
  );
}

function Activity({
  lesson,
  attempt,
  home,
  csrf,
}: Current & { home: () => void }) {
  const [submitted, setSubmitted] = useState<Record<number, string>>({});
  const [index, setIndex] = useState(0),
    [answer, setAnswer] = useState(""),
    [feedback, setFeedback] = useState<Correction>(),
    [grade, setGrade] = useState<Grade>();
  const task = useTask();
  const { attemptId, questions, mode } = attempt;
  const question = questions[index],
    url = "student/attempts/" + attemptId;
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [grade, index]);
  const guard = useGuard(
    attemptId,
    attempt.enforceExit,
    !!grade || !!feedback?.finished,
    csrf,
  );
  const [responses, updateResponses] = useState<Record<number, string>>({});
  if (!grade && guard.state !== "active")
    return (
      <section className="card work">
        <h1>Actividad interrumpida</h1>
        <p>Se detectó una salida. Las demás sesiones conservan su progreso.</p>
        {guard.state === "done" ? (
          <button onClick={home}>{back}</button>
        ) : guard.state === "pending" ? (
          <p>Confirmando el estado del intento…</p>
        ) : (
          <button onClick={guard.retry}>Volver a conectar</button>
        )}
      </section>
    );
  if (grade)
    return (
      <section className="work">
        <div className="card result">
          {grade.passed && <CheckCircle2 size={38} />}
          <h1>
            {grade.pending
              ? "Pendiente de revisión"
              : grade.passed
                ? "¡Sesión aprobada!"
                : "Refuerzo pendiente"}
          </h1>
          {!grade.pending && (
            <h2>
              {percent(grade)} · {grade.correct} de {grade.total} correctas
            </h2>
          )}
          <p>
            {grade.pending
              ? "La nota se calculará al terminar la revisión docente."
              : grade.passed
                ? "Tu progreso quedó guardado."
                : "Completá el refuerzo de los temas pendientes antes del próximo intento."}
          </p>
          <button onClick={home}>{back}</button>
        </div>
        <h2>Tus respuestas</h2>
        {grade.feedback.map((f) => (
          <article className="card" key={f.questionId}>
            <h3>{questions.find((q) => q.id === f.questionId)?.prompt}</h3>
            <p>Tu respuesta fue «{submitted[f.questionId]}».</p>
            <Explanation feedback={f} />
            <Review attempt={attemptId} id={f.questionId} />
          </article>
        ))}
      </section>
    );
  return (
    <section className="work">
      {!feedback?.finished && (
        <button
          className="plain link"
          disabled={task.busy}
          onClick={() => {
            if (attempt.enforceExit) {
              if (confirm("¿Salir y anular el intento actual?"))
                guard.exit("Salida voluntaria");
              return;
            }
            if (
              mode !== "EXAM" ||
              window.confirm(
                "¿Salir de la evaluación? Las respuestas sin entregar se perderán.",
              )
            )
              home();
          }}
        >
          <ArrowLeft size={17} />
          {back}
        </button>
      )}
      <p className="number">
        {labels[mode]} · Sesión {lesson.position}
        {(attempt.sectionCount || 0) > 1 && (
          <>
            {" "}
            · Apartado {attempt.sectionIndex} de {attempt.sectionCount}
          </>
        )}
      </p>
      <h1>{lesson.title}</h1>
      {guard.offline && (
        <p className="notice bad">
          Sin conexión. Conservá la página abierta y reintentá al volver
          internet.
        </p>
      )}
      {lesson.instructions && <p>{lesson.instructions}</p>}
      {attempt.enforceExit && (
        <small>Si salís o cambiás de pestaña se reinicia este intento.</small>
      )}
      {mode === "EXAM" ? (
        <form
          className="stack"
          onSubmit={(e) => {
            e.preventDefault();
            const data = new FormData(e.currentTarget);
            const answers = questions.map((q) => ({
              questionId: q.id,
              answer: String(data.get(String(q.id))),
            }));
            setSubmitted(
              Object.fromEntries(answers.map((a) => [a.questionId, a.answer])),
            );
            void task.run(async () =>
              setGrade(await post<Grade>(url + "/submit", { answers })),
            );
          }}
        >
          <p>
            Necesitás 80 % para aprobar. Revisá tus respuestas antes de
            entregar.
          </p>
          {questions.map((q, i) => (
            <article className="card" key={q.id}>
              <p className="number">
                Pregunta {i + 1} {q.section ? "· " + q.section : ""}
              </p>
              <PromptField
                q={q}
                value={responses[q.id] || ""}
                onChange={(v) => updateResponses({ ...responses, [q.id]: v })}
              />
              <Review attempt={attemptId} id={q.id} />
            </article>
          ))}
          <ErrorText error={task.error} />
          <button disabled={task.busy}>
            {task.busy ? "Entregando…" : "Entregar evaluación"}
          </button>
        </form>
      ) : (
        <article className="card" key={question.id}>
          <div className="bar">
            <progress
              max={questions.length}
              value={index + (feedback ? 1 : 0)}
              aria-label="Preguntas respondidas"
            />
            <span>
              {index + 1} de {questions.length}
            </span>
          </div>
          <form
            className="stack"
            onSubmit={(e) => {
              e.preventDefault();
              if (feedback) return;
              void task.run(async () =>
                setFeedback(
                  await post<Correction>(url + "/answer", {
                    questionId: question.id,
                    answer,
                  }),
                ),
              );
            }}
          >
            {question.section && <h3>{question.section}</h3>}
            <PromptField
              q={question}
              focus
              value={answer}
              onChange={setAnswer}
              disabled={!!feedback || task.busy}
            />
            <ErrorText error={task.error} />
            {!feedback && (
              <button disabled={task.busy || !answer.trim()}>Comprobar</button>
            )}
          </form>
          {feedback && (
            <>
              <Explanation feedback={feedback} />
              <button
                className="full"
                onClick={() => {
                  if (feedback.finished) home();
                  else {
                    setFeedback(undefined);
                    setAnswer("");
                    setIndex(index + 1);
                  }
                }}
              >
                {feedback.finished ? back : "Siguiente"}
                <ArrowRight size={18} />
              </button>
            </>
          )}
          <Review attempt={attemptId} id={question.id} />
        </article>
      )}
    </section>
  );
}
