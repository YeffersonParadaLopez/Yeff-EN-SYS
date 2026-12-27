import { useState } from "react";
import { BookCopy, Plus, Trash2, Eye, Save } from "lucide-react";
import type { Draft, Group, Question, SectionQuota, Minutes } from "./domain";
import { get, post, useTask, useList, ApiError } from "./api";
import { ErrorText, Modal } from "./ui";
import { PromptField } from "./PromptField";
const defaults = {
  video: 10,
  guided: 20,
  intensive: 35,
  integration: 10,
  exam: 15,
};
export const stages = {
  video: "Video",
  guided: "Guiada",
  intensive: "Intensiva",
  integration: "Integración",
  exam: "Evaluación",
};
const fields = {
  TEXT: "Respuesta corta",
  VOCABULARY: "Vocabulario",
  TRANSLATION: "Traducción",
  ES_EN: "Español a inglés",
  EN_ES: "Inglés a español",
  SENTENCE: "Formación de oraciones",
  ORDER: "Ordenar palabras",
  SUBJECT: "Identificar sujeto",
  VERB: "Identificar verbo",
  COMPLEMENT: "Identificar complemento",
  GRAMMAR: "Identificación gramatical",
  BLANK: "Completar espacios",
  CHOICE: "Selección múltiple",
  TRUE_FALSE: "Verdadero o falso",
  CORRECT: "Corrección de errores",
  POSITIVE: "Forma afirmativa",
  NEGATIVE: "Forma negativa",
  QUESTION: "Forma interrogativa",
  READING: "Comprensión lectora",
  OPEN: "Producción escrita",
};
const empty = (): Question => ({
  topic: "",
  prompt: "",
  answers: [""],
  explanation: "",
  difficulty: 1,
});
const initial = (): Draft => ({
  title: "",
  questionsPerAttempt: 1,
  questions: [empty()],
  examQuestions: [],
  minutes: defaults,
});
const cleaned = (bank: Question[]) =>
  bank.map((q) => ({
    ...q,
    answers: q.answers
      .map((a) => (q.spaceSensitive ? a : a.trim()))
      .filter((s) => s.trim().length),
    options: q.options?.map((a) => a.trim()).filter(Boolean),
    commonErrors: q.commonErrors?.filter(
      (e) => e.answer.trim() && e.explanation.trim(),
    ),
  }));
export function Editor({
  group,
  blockNo,
  originalId,
  initialDraft,
  close,
  done,
}: {
  group: Group;
  blockNo?: number;
  originalId?: number;
  initialDraft?: Draft;
  close: () => void;
  done: (msg?: string) => void;
}) {
  const [draft, set] = useState(initialDraft || initial);
  const [id, setId] = useState(originalId);
  const [edited, setEdited] = useState(false),
    [preview, show] = useState(false),
    [exam, setExam] = useState(false);
  const task = useTask();
  const bank = exam ? draft.examQuestions || [] : draft.questions;
  const count = exam
    ? draft.examQuestionsPerAttempt || 0
    : draft.questionsPerAttempt;
  const minutes = draft.minutes || defaults;
  const sectionNames = [
    ...new Set(draft.questions.map((q) => q.section?.trim() || "")),
  ];
  const configured = draft.practiceSections || [];
  const sectioned = configured.length > 0;
  const sectionSizes = sectionNames.map((name) => ({
    name,
    available: draft.questions.filter((q) => q.section?.trim() === name).length,
  }));
  function changeSections(sections: SectionQuota[]) {
    update({
      practiceSections: sections,
      questionsPerAttempt: sections.length
        ? sections.reduce((a, b) => a + b.count, 0)
        : draft.questionsPerAttempt,
    });
  }
  const sectionError =
    sectioned &&
    (sectionNames.includes("") ||
      configured.length !== sectionNames.length ||
      draft.questionsPerAttempt > 50 ||
      configured.some(
        (q) =>
          !q.count ||
          q.count >
            (sectionSizes.find((s) => s.name === q.name)?.available || 0),
      ));
  const sectionControls = (
    <div className="stack section-config">
      <label className="check">
        <input
          type="checkbox"
          checked={sectioned}
          disabled={
            !sectioned &&
            (sectionNames.includes("") || sectionNames.length > 50)
          }
          onChange={(e) =>
            changeSections(
              e.target.checked
                ? sectionNames.map((name) => ({ name, count: 1 }))
                : [],
            )
          }
        />
        Dividir la práctica por apartados
      </label>
      {sectionNames.includes("") && (
        <small>
          Completá el campo Apartado en cada pregunta para definir cuántas se
          sortean de cada banco.
        </small>
      )}
      {sectioned && (
        <>
          <small>
            Se guarda el avance al terminar cada apartado. Elegí hasta 50
            ejercicios en total.
          </small>
          {configured.map(({ name, count }, i) => {
            const available =
              sectionSizes.find((x) => x.name === name)?.available || 0;
            return (
              <div className="row spread" key={name}>
                <label>
                  {i + 1}. {name} · {available} disponibles
                  <input
                    type="number"
                    min={1}
                    max={available}
                    value={count || ""}
                    required
                    onChange={(e) =>
                      changeSections(
                        configured.map((q, j) =>
                          j === i ? { ...q, count: +e.target.value } : q,
                        ),
                      )
                    }
                  />
                </label>
                {i > 0 && (
                  <button
                    className="secondary"
                    type="button"
                    onClick={() => {
                      const order = [...configured];
                      order.splice(i, 1);
                      order.splice(i - 1, 0, configured[i]);
                      changeSections(order);
                    }}
                  >
                    Subir apartado
                  </button>
                )}
              </div>
            );
          })}
          {sectionError && !sectionNames.includes("") && (
            <button
              type="button"
              className="secondary"
              onClick={() =>
                changeSections(
                  sectionSizes.map(({ name, available }) => ({
                    name,
                    count: Math.min(
                      available,
                      configured.find((q) => q.name === name)?.count || 1,
                    ),
                  })),
                )
              }
            >
              Actualizar apartados según las preguntas
            </button>
          )}
        </>
      )}
    </div>
  );
  function update(patch: Partial<Draft>) {
    set({ ...draft, ...patch });
    setEdited(true);
  }
  function updateBank(list: Question[]) {
    update(
      exam
        ? {
            examQuestions: list,
            examQuestionsPerAttempt: list.length
              ? draft.examQuestionsPerAttempt || 1
              : undefined,
          }
        : { questions: list },
    );
  }
  function edit(index: number, changes: Partial<Question>) {
    updateBank(bank.map((q, i) => (i === index ? { ...q, ...changes } : q)));
  }
  function leave() {
    if (!edited || window.confirm("¿Descartar los cambios sin guardar?"))
      close();
  }
  const clean = {
    ...draft,
    questions: cleaned(draft.questions),
    examQuestions: cleaned(draft.examQuestions || []),
  };
  const separate = !!clean.examQuestions.length;
  const small =
    draft.questionsPerAttempt > clean.questions.length ||
    !!(
      separate &&
      (draft.examQuestionsPerAttempt || 1) > clean.examQuestions.length
    );
  const invalid = [...clean.questions, ...clean.examQuestions].some(
    (q) =>
      !q.answers.length ||
      q.answers.length > 12 ||
      q.answers.some((a) => a.length > 250) ||
      !q.topic.trim() ||
      !q.prompt.trim() ||
      !q.explanation.trim(),
  );
  function save(publish: boolean) {
    void task.run(async () => {
      if (!draft.title.trim())
        throw new ApiError(400, "Dale un título a la sesión.");
      const content = {
        ...clean,
        examQuestionsPerAttempt: separate
          ? draft.examQuestionsPerAttempt
          : draft.questionsPerAttempt,
      };
      let lesson = id;
      if (!lesson) {
        const path =
          "teacher/groups/" +
          group.id +
          "/blocks/" +
          (blockNo || group.activeBlock || 1) +
          "/drafts";
        const result = await post<{ id: number }>(path, content);
        lesson = result.id;
        setId(lesson);
      } else await post("teacher/lessons/" + lesson + "/draft", content);
      setEdited(false);
      if (publish) await post("teacher/lessons/" + lesson + "/publish");
      done(publish ? "Sesión publicada." : "Borrador guardado.");
    });
  }
  return (
    <Modal
      wide
      title={originalId ? "Editar sesión" : "Nueva sesión"}
      close={leave}
      busy={task.busy}
    >
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault();
          if (!small && !invalid && !sectionError) save(true);
        }}
      >
        <div className="toolrow">
          <button
            className="secondary"
            type="button"
            disabled={task.busy}
            onClick={() => {
              if (
                (edited || originalId) &&
                !confirm("¿Cargar la plantilla de saludos en el editor?")
              )
                return;
              void task.run(async () => {
                set(await get<Draft>("teacher/template"));
                setExam(false);
                setEdited(true);
              });
            }}
          >
            <BookCopy size={16} />
            Usar plantilla
          </button>
          <button
            type="button"
            className="secondary"
            onClick={() => show(!preview)}
          >
            <Eye size={16} />
            {preview ? "Volver al editor" : "Vista de alumno"}
          </button>
          {id && (
            <Versions
              id={id}
              use={(v) => {
                set(v);
                setEdited(true);
                setExam(false);
              }}
            />
          )}
        </div>
        {preview ? (
          <Preview draft={draft} exam={exam} />
        ) : (
          <>
            <label>
              Título
              <input
                required
                maxLength={100}
                value={draft.title}
                onChange={(e) => update({ title: e.target.value })}
              />
            </label>
            <details>
              <summary>
                Instrucciones y tiempos ·{" "}
                {Object.values(minutes).reduce((a, b) => a + b, 0)} min
              </summary>
              <div className="stack question">
                <label>
                  Instrucciones
                  <textarea
                    value={draft.instructions || ""}
                    maxLength={1000}
                    onChange={(e) => update({ instructions: e.target.value })}
                  />
                </label>
                <div className="durations">
                  {(Object.keys(stages) as (keyof Minutes)[]).map((key) => (
                    <label key={key}>
                      {stages[key]}
                      <input
                        type="number"
                        min={0}
                        max={180}
                        value={minutes[key]}
                        onChange={(e) =>
                          update({
                            minutes: { ...minutes, [key]: +e.target.value },
                          })
                        }
                      />
                    </label>
                  ))}
                </div>
              </div>
            </details>
            <div className="tabs">
              <button
                type="button"
                className="plain"
                aria-pressed={!exam}
                onClick={() => setExam(false)}
              >
                Práctica · {draft.questions.length}
              </button>
              <button
                type="button"
                className="plain"
                aria-pressed={exam}
                onClick={() => setExam(true)}
              >
                Evaluación ·{" "}
                {separate ? clean.examQuestions.length : "compartida"}
              </button>
            </div>
            {!exam && sectionControls}
            {exam && !separate ? (
              <p>
                Se usa el banco de práctica. Para separar el examen, agregá
                preguntas acá y usá los mismos temas de la práctica.
              </p>
            ) : (
              <>
                <label>
                  {exam ? "Preguntas por examen" : "Preguntas por intento"}
                  <input
                    required
                    min={1}
                    max={50}
                    type="number"
                    readOnly={sectioned && !exam}
                    value={count || ""}
                    onChange={(e) =>
                      update(
                        exam
                          ? { examQuestionsPerAttempt: +e.target.value }
                          : { questionsPerAttempt: +e.target.value },
                      )
                    }
                  />
                </label>
                {!small && !separate && bank.length < 2 * count && (
                  <p className="notice bad">
                    Se repetirán preguntas entre la práctica y el examen.
                    Prepará al menos {2 * count} preguntas o separá los bancos.
                  </p>
                )}
              </>
            )}
            <div className="question-list" key={String(exam)}>
              {bank.map((q, i) => (
                <details key={i} open={i === 0 || undefined}>
                  <summary>
                    {i + 1}. {q.topic || "Sin tema"} · {q.prompt?.slice(0, 56)}
                  </summary>
                  <div className="question stack">
                    <div className="pair">
                      <label>
                        Tema
                        <input
                          maxLength={80}
                          value={q.topic}
                          onChange={(e) => edit(i, { topic: e.target.value })}
                        />
                      </label>
                      <label>
                        Apartado
                        <input
                          placeholder="Práctica guiada"
                          maxLength={100}
                          value={q.section || ""}
                          onChange={(e) => edit(i, { section: e.target.value })}
                        />
                      </label>
                    </div>
                    <details>
                      <summary>Etiquetas docentes y refuerzo</summary>
                      <div className="stack">
                        <div className="pair">
                          <label>
                            Habilidad
                            <input
                              maxLength={100}
                              value={q.skill || ""}
                              onChange={(e) =>
                                edit(i, { skill: e.target.value })
                              }
                            />
                          </label>
                          <label>
                            Tipo de error
                            <input
                              maxLength={100}
                              value={q.errorType || ""}
                              onChange={(e) =>
                                edit(i, { errorType: e.target.value })
                              }
                            />
                          </label>
                        </div>
                        <label>
                          Objetivo
                          <input
                            maxLength={100}
                            value={q.objective || ""}
                            onChange={(e) =>
                              edit(i, { objective: e.target.value })
                            }
                          />
                        </label>
                        {(exam || !separate) && (
                          <label>
                            Dirigir el refuerzo a
                            <select
                              value={q.reinforcementSection || ""}
                              onChange={(e) =>
                                edit(i, {
                                  reinforcementSection: e.target.value,
                                })
                              }
                            >
                              <option value="">
                                Cualquier apartado del mismo tema
                              </option>
                              {[
                                ...new Set([
                                  q.reinforcementSection,
                                  ...draft.questions
                                    .filter(
                                      (x) => x.topic.trim() === q.topic.trim(),
                                    )
                                    .map((x) => x.section?.trim()),
                                ]),
                              ]
                                .filter(Boolean)
                                .map((s) => (
                                  <option key={s} value={s}>
                                    {s}
                                  </option>
                                ))}
                            </select>
                          </label>
                        )}
                      </div>
                    </details>
                    <div className="pair">
                      <label>
                        Tipo
                        <select
                          value={q.type || "TEXT"}
                          onChange={(e) =>
                            edit(i, {
                              type: e.target.value,
                              options:
                                e.target.value === "TRUE_FALSE"
                                  ? ["True", "False"]
                                  : [],
                            })
                          }
                        >
                          {Object.entries(fields).map(([value, label]) => (
                            <option key={value} value={value}>
                              {label}
                            </option>
                          ))}
                        </select>
                      </label>
                      <label>
                        Dificultad
                        <select
                          value={q.difficulty}
                          onChange={(e) =>
                            edit(i, { difficulty: +e.target.value })
                          }
                        >
                          <option value="1">Inicial</option>
                          <option value="2">Media</option>
                          <option value="3">Alta</option>
                        </select>
                      </label>
                    </div>
                    <label>
                      Consigna
                      <textarea
                        maxLength={500}
                        value={q.prompt}
                        onChange={(e) => edit(i, { prompt: e.target.value })}
                      />
                    </label>
                    {["CHOICE", "TRUE_FALSE", "ORDER"].includes(
                      q.type || "",
                    ) && (
                      <label>
                        {q.type === "ORDER" ? "Palabras mezcladas" : "Opciones"}{" "}
                        · una por línea
                        <textarea
                          value={q.options?.join("\n") || ""}
                          onChange={(e) =>
                            edit(i, { options: e.target.value.split("\n") })
                          }
                        />
                      </label>
                    )}
                    <label>
                      Respuestas válidas
                      <textarea
                        value={q.answers.join("\n")}
                        onChange={(e) =>
                          edit(i, { answers: e.target.value.split("\n") })
                        }
                      />
                      <small>
                        Una por línea. La primera se utiliza como referencia.
                        Hasta 12 variantes de 250 caracteres.
                      </small>
                    </label>
                    <label>
                      Explicación
                      <textarea
                        maxLength={500}
                        value={q.explanation}
                        onChange={(e) =>
                          edit(i, { explanation: e.target.value })
                        }
                      />
                    </label>
                    <details>
                      <summary>Reglas y errores frecuentes</summary>
                      <div className="stack question">
                        {(
                          [
                            ["caseSensitive", "Distinguir mayúsculas"],
                            ["punctuationSensitive", "Distinguir puntuación"],
                            ["spaceSensitive", "Distinguir espacios"],
                          ] as const
                        ).map(([k, v]) => (
                          <label key={k} className="check">
                            <input
                              type="checkbox"
                              checked={q[k] ?? k === "punctuationSensitive"}
                              onChange={(e) =>
                                edit(i, { [k]: e.target.checked })
                              }
                            />
                            {v}
                          </label>
                        ))}
                        {(q.commonErrors || []).map((err, j) => (
                          <div className="pair" key={j}>
                            <label>
                              Respuesta errónea
                              <input
                                maxLength={250}
                                value={err.answer}
                                onChange={(e) =>
                                  edit(i, {
                                    commonErrors: q.commonErrors!.map((a, b) =>
                                      b === j
                                        ? { ...a, answer: e.target.value }
                                        : a,
                                    ),
                                  })
                                }
                              />
                            </label>
                            <label>
                              Explicación del error
                              <input
                                maxLength={500}
                                value={err.explanation}
                                onChange={(e) =>
                                  edit(i, {
                                    commonErrors: q.commonErrors!.map((a, b) =>
                                      b === j
                                        ? { ...a, explanation: e.target.value }
                                        : a,
                                    ),
                                  })
                                }
                              />
                            </label>
                          </div>
                        ))}
                        <small>Dejá vacío un error para quitarlo.</small>
                        <button
                          className="secondary"
                          type="button"
                          disabled={(q.commonErrors || []).length >= 12}
                          onClick={() =>
                            edit(i, {
                              commonErrors: [
                                ...(q.commonErrors || []),
                                { answer: "", explanation: "" },
                              ],
                            })
                          }
                        >
                          Agregar error frecuente
                        </button>
                      </div>
                    </details>
                    {(bank.length > 1 || exam) && (
                      <button
                        className="plain danger"
                        type="button"
                        onClick={() =>
                          updateBank(bank.filter((_, j) => j !== i))
                        }
                      >
                        <Trash2 size={17} />
                        Quitar pregunta
                      </button>
                    )}
                  </div>
                </details>
              ))}
            </div>
            {bank.length < 200 && (
              <button
                className="secondary"
                type="button"
                onClick={(e) => {
                  const form = e.currentTarget.form!;
                  updateBank([...bank, empty()]);
                  requestAnimationFrame(() => {
                    const el = form.querySelector<HTMLDetailsElement>(
                      ".question-list > details:last-child",
                    );
                    if (el) {
                      el.open = true;
                      el.querySelector("input")?.focus();
                    }
                  });
                }}
              >
                <Plus size={18} />
                Agregar pregunta
              </button>
            )}
          </>
        )}
        <div className="publish">
          <ErrorText
            error={
              task.error ||
              (sectionError
                ? "Revisá el nombre y la cantidad de cada apartado."
                : small
                  ? "Agregá más preguntas o reducí la cantidad por intento."
                  : "")
            }
          />
          {invalid && !small && (
            <small>
              Completá las consignas, temas, variantes y explicaciones para
              publicar.
            </small>
          )}
          <div className="toolrow">
            <button
              type="button"
              className="secondary"
              disabled={task.busy}
              onClick={() => save(false)}
            >
              <Save size={17} />
              Guardar borrador
            </button>
            <button disabled={task.busy || invalid || small || sectionError}>
              {task.busy ? "Guardando…" : "Publicar sesión"}
            </button>
          </div>
        </div>
      </form>
    </Modal>
  );
}

function Versions({ id, use }: { id: number; use: (v: Draft) => void }) {
  const url = "teacher/lessons/" + id + "/versions";
  const list = useList<{ version: number; title: string }>(url);
  const task = useTask();
  return list.items?.length ? (
    <label>
      Historial
      <select
        value=""
        onChange={(e) => {
          const value = e.target.value;
          if (
            value &&
            confirm(
              "¿Cargar esta versión en el editor? Los cambios sin guardar se perderán.",
            )
          )
            void task.run(async () => use(await get<Draft>(url + "/" + value)));
        }}
      >
        <option value="">Ver versión…</option>
        {list.items.map((v) => (
          <option key={v.version} value={v.version}>
            v{v.version} · {v.title}
          </option>
        ))}
      </select>
      <ErrorText error={task.error} />
    </label>
  ) : null;
}

function Preview({ draft, exam }: { draft: Draft; exam: boolean }) {
  const [values, set] = useState<Record<number, string>>({});
  const bank =
    exam && draft.examQuestions?.length ? draft.examQuestions : draft.questions;
  return (
    <div className="stack">
      <h2>{draft.title}</h2>
      <p>{draft.instructions}</p>
      <small>
        Vista previa de {exam ? "evaluación" : "práctica"}. Las respuestas no
        crean intentos.
      </small>
      {(!exam && draft.practiceSections?.length
        ? draft.practiceSections.flatMap((s) =>
            bank.filter((q) => q.section?.trim() === s.name).slice(0, s.count),
          )
        : bank
      )
        .slice(
          0,
          exam
            ? draft.examQuestionsPerAttempt || draft.questionsPerAttempt
            : draft.questionsPerAttempt,
        )
        .map((q, i) => (
          <div key={i} className="card">
            <p>{q.section}</p>
            <PromptField
              q={{ ...q, id: i + 1 }}
              value={values[i] || ""}
              onChange={(v) => set({ ...values, [i]: v })}
            />
          </div>
        ))}
    </div>
  );
}
