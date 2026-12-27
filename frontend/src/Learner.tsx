import { useEffect, useState } from "react";
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  LockKeyhole,
  MessageCircleQuestion,
} from "lucide-react";
import { post, useList, useTask } from "./api";
import { Empty, ErrorText, Reload, Score } from "./ui";
import {
  percent,
  type Attempt,
  type Correction,
  type Feedback,
  type Grade,
  type StudentLesson,
} from "./domain";

const labels = {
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
type Current = { lesson: StudentLesson; attempt: Attempt };

export function Learner() {
  const { items, error, loading, refresh } =
    useList<StudentLesson>("student/lessons");
  const [current, setCurrent] = useState<Current>();
  const task = useTask();
  function home() {
    setCurrent(undefined);
    refresh();
    window.scrollTo(0, 0);
  }
  if (current) return <Activity {...current} home={home} />;
  return (
    <>
      <div className="heading">
        <h1>Mis sesiones</h1>
        <Reload refresh={refresh} loading={loading} />
      </div>
      <ErrorText error={error || task.error} />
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
        Array.from(new Set(items.map((l) => l.groupName))).map((name) => {
          const group = items.filter((l) => l.groupName === name);
          const count = group.filter((l) => l.status === "PASSED").length;
          return (
            <section key={name}>
              <div className="banner">
                <div>
                  <span>{name}</span>
                  <h2>Bloque 1</h2>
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
                          : l.questionCount + " preguntas por intento"}
                      </p>
                      {l.results.length > 0 && (
                        <details>
                          <summary>
                            Resultados · {percent(l.results.at(-1)!)}
                          </summary>
                          {l.results.map((r, index) => (
                            <p key={r.attemptId}>
                              Intento {index + 1} · {r.correct}/{r.total}{" "}
                              <Score result={r} />
                            </p>
                          ))}
                        </details>
                      )}
                      {l.status !== "PASSED" && (
                        <button
                          disabled={task.busy || loading}
                          onClick={() =>
                            task.run(async () => {
                              const attempt = await post<Attempt>(
                                "student/lessons/" + l.id + "/start",
                              );
                              setCurrent({ lesson: l, attempt });
                              window.scrollTo(0, 0);
                            })
                          }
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

function Activity({ lesson, attempt, home }: Current & { home: () => void }) {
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
  if (grade)
    return (
      <section className="work">
        <div className="card result">
          {grade.passed && <CheckCircle2 size={38} />}
          <h1>{grade.passed ? "¡Sesión aprobada!" : "Refuerzo pendiente"}</h1>
          <h2>
            {percent(grade)} · {grade.correct} de {grade.total} correctas
          </h2>
          <p>
            {grade.passed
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
      </p>
      <h1>{lesson.title}</h1>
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
              <label>
                <span className="number">Pregunta {i + 1}</span>
                <span className="prompt">{q.prompt}</span>
                <input
                  name={String(q.id)}
                  placeholder="Tu respuesta"
                  required
                  pattern=".*\S.*"
                  maxLength={250}
                  spellCheck={false}
                  autoComplete="off"
                />
              </label>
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
            <label>
              <span className="prompt">{question.prompt}</span>
              <input
                autoFocus
                value={answer}
                onChange={(e) => setAnswer(e.target.value)}
                disabled={!!feedback || task.busy}
                required
                placeholder="Tu respuesta"
                spellCheck={false}
                maxLength={250}
                autoComplete="off"
              />
            </label>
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
