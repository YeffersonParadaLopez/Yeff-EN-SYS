import { useState } from "react";
import { BookCopy, Plus, Trash2 } from "lucide-react";
import type { Draft, Group, Question } from "./domain";
import { get, post, useTask } from "./api";
import { ErrorText, Modal } from "./ui";

function blank(): Question {
  return {
    topic: "",
    prompt: "",
    answers: [""],
    explanation: "",
    difficulty: 1,
  };
}
function initial(): Draft {
  return { title: "", questionsPerAttempt: 1, questions: [blank()] };
}
export function Editor({
  group,
  close,
  done,
}: {
  group: Group;
  close: () => void;
  done: () => void;
}) {
  const [draft, set] = useState(initial),
    [edited, setEdited] = useState(false);
  const task = useTask();
  function update(changes: Partial<Draft>) {
    set({ ...draft, ...changes });
    setEdited(true);
  }
  function edit(index: number, changes: Partial<Question>) {
    update({
      questions: draft.questions.map((q, i) =>
        i === index ? { ...q, ...changes } : q,
      ),
    });
  }
  function leave() {
    if (!edited || window.confirm("¿Descartar esta sesión sin publicar?"))
      close();
  }
  const clean = draft.questions.map((q) => ({
    ...q,
    answers: q.answers.map((a) => a.trim()).filter(Boolean),
  }));
  const invalid = clean.some(
    (q) =>
      q.answers.length === 0 ||
      q.answers.length > 12 ||
      q.answers.some((a) => a.length > 250),
  );
  return (
    <Modal wide title="Nueva sesión" close={leave} busy={task.busy}>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault();
          if (invalid) return;
          void task.run(async () => {
            await post("teacher/groups/" + group.id + "/lessons", {
              ...draft,
              questions: clean,
            });
            done();
          });
        }}
      >
        <div className="row spread noline">
          <p>
            {group.name} · Sesión {group.lessons.length + 1}
          </p>
          <button
            className="secondary"
            type="button"
            disabled={task.busy}
            onClick={() => {
              if (
                edited &&
                !window.confirm(
                  "¿Reemplazar el borrador por la plantilla de saludos?",
                )
              )
                return;
              void task.run(async () => {
                set(await get<Draft>("teacher/template"));
                setEdited(true);
              });
            }}
          >
            <BookCopy size={18} />
            Usar plantilla
          </button>
        </div>
        <div className="pair">
          <label>
            Título
            <input
              required
              maxLength={100}
              value={draft.title}
              onChange={(e) => update({ title: e.target.value })}
            />
          </label>
          <label>
            Preguntas por intento
            <input
              required
              type="number"
              min={1}
              max={draft.questions.length}
              value={draft.questionsPerAttempt || ""}
              onChange={(e) => update({ questionsPerAttempt: +e.target.value })}
            />
          </label>
        </div>
        <p className="muted">
          Hay {draft.questions.length} preguntas en el banco. La práctica y la
          evaluación usan el mismo banco.
        </p>
        {draft.questionsPerAttempt > draft.questions.length ? (
          <ErrorText error="Agregá más preguntas o reducí la cantidad por intento." />
        ) : (
          draft.questions.length < 2 * draft.questionsPerAttempt && (
            <p className="notice bad">
              Se repetirán preguntas entre la práctica y el examen. Para
              evitarlo, prepará al menos {2 * draft.questionsPerAttempt}{" "}
              preguntas.
            </p>
          )
        )}
        {draft.questions.map((q, i) => (
          <details
            open={i === 0 || undefined}
            key={i}
            onToggle={(e) => {
              if (
                !e.currentTarget.open &&
                e.currentTarget.querySelector(":invalid")
              )
                e.currentTarget.open = true;
            }}
          >
            <summary>
              Pregunta {i + 1} · {q.topic || "Sin tema"}
            </summary>
            <div className="stack question">
              <div className="pair">
                <label>
                  Tema
                  <input
                    required
                    maxLength={80}
                    value={q.topic}
                    onChange={(e) => edit(i, { topic: e.target.value })}
                  />
                </label>
                <label>
                  Dificultad
                  <select
                    value={q.difficulty}
                    onChange={(e) => edit(i, { difficulty: +e.target.value })}
                  >
                    <option value={1}>Inicial</option>
                    <option value={2}>Media</option>
                    <option value={3}>Alta</option>
                  </select>
                </label>
              </div>
              <label>
                Consigna
                <textarea
                  required
                  maxLength={500}
                  value={q.prompt}
                  onChange={(e) => edit(i, { prompt: e.target.value })}
                />
              </label>
              <label>
                Respuestas válidas
                <textarea
                  required
                  value={q.answers.join("\n")}
                  onChange={(e) =>
                    edit(i, { answers: e.target.value.split("\n") })
                  }
                />
                <small>
                  Una variante por línea. Hasta 12 variantes de 250 caracteres.
                  Se respeta la puntuación.
                </small>
              </label>
              <label>
                Explicación
                <textarea
                  required
                  maxLength={500}
                  value={q.explanation}
                  onChange={(e) => edit(i, { explanation: e.target.value })}
                />
              </label>
              {draft.questions.length > 1 && (
                <button
                  type="button"
                  className="plain danger"
                  onClick={() =>
                    update({
                      questions: draft.questions.filter(
                        (_, index) => index !== i,
                      ),
                    })
                  }
                >
                  <Trash2 size={16} />
                  Quitar pregunta
                </button>
              )}
            </div>
          </details>
        ))}
        {draft.questions.length < 50 && (
          <button
            type="button"
            className="secondary"
            onClick={(e) => {
              const form = e.currentTarget.form!;
              update({ questions: [...draft.questions, blank()] });
              requestAnimationFrame(() => {
                const last = Array.from(form.querySelectorAll("details")).at(
                  -1,
                );
                if (last) {
                  last.open = true;
                  last.querySelector("input")?.focus();
                }
              });
            }}
          >
            <Plus size={18} />
            Agregar pregunta
          </button>
        )}
        <div className="publish">
          <ErrorText
            error={
              task.error ||
              (!invalid ||
              !edited ||
              draft.questionsPerAttempt > draft.questions.length
                ? ""
                : "Revisá la cantidad y la longitud de las respuestas válidas.")
            }
          />
          <small>
            La sesión quedará visible para toda la clase. Por ahora, solo podés
            editarla antes de publicar.
          </small>
          <button
            disabled={
              task.busy ||
              invalid ||
              draft.questionsPerAttempt > draft.questions.length
            }
          >
            {task.busy ? "Procesando…" : "Publicar sesión"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
