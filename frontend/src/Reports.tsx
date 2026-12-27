import { useState, useEffect } from "react";
import { Printer, Save, ClipboardList } from "lucide-react";
import { get, post, useList, useTask, message } from "./api";
import type { Group } from "./domain";
import { ErrorText, Success, Reload } from "./ui";
type Issue = {
  attemptId: number;
  questionId: number;
  displayName: string;
  title: string;
  prompt: string;
  answer: string;
  expected: string;
};
type Incident = {
  attemptId: number;
  displayName: string;
  title: string;
  reason: string;
  occurredAt: string;
  reviewed: boolean;
};
type Plan = { text: string; errorWeight: number; requestWeight: number };
type Student = {
  studentId: number;
  name: string;
  reinforcements: number;
  seconds: number;
};
type Test = {
  studentId: number;
  lessonId: number;
  version: number;
  title: string;
  total: number;
  correct: number;
  date: string;
};
type Topic = {
  topic: string;
  students: number;
  errors: number;
  firstErrors: number;
  requests: number;
  combined: number;
  mistakes: number;
  mostMissed: string;
};
type Stats = {
  plan: Plan;
  students: Student[];
  exams: Test[];
  topics: Topic[];
  written: { studentId: number; title: string; grade: number; date: string }[];
};
const pretty = (date: string) =>
  new Date(date).toLocaleString("es-HN", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "America/Tegucigalpa",
  });
const grades = (values: number[]) =>
  values.length
    ? Number((values.reduce((a, b) => a + b, 0) / values.length).toFixed(1)) +
      " %"
    : "—";
const mean = (list: Test[]) =>
  grades(list.map((x) => (100 * x.correct) / x.total));
export function Oversight({
  group,
  refresh,
}: {
  group: Group;
  refresh: () => void;
}) {
  const base = "teacher/groups/" + group.id;
  const queue = useList<Issue>(base + "/pending"),
    log = useList<Incident>(base + "/incidents"),
    task = useTask();
  const reload = () => {
    refresh();
    queue.refresh();
    log.refresh();
  };
  function decide(item: Issue, accept: boolean, addVariant = false) {
    void task.run(async () => {
      await post(
        "teacher/attempts/" +
          item.attemptId +
          "/questions/" +
          item.questionId +
          "/decide",
        { accept, addVariant },
      );
      reload();
    });
  }
  return (
    <section className="card stack">
      <div className="heading">
        <h2>Respuestas por revisar</h2>
        <Reload loading={queue.loading || log.loading} refresh={reload} />
      </div>
      <ErrorText error={queue.error || log.error || task.error} />
      {!queue.items?.length && !queue.loading && (
        <p>Sin respuestas abiertas pendientes.</p>
      )}
      {queue.items?.map((item) => (
        <div
          key={item.attemptId + "-" + item.questionId}
          className="stack review-item"
        >
          <h3>
            {item.displayName} · {item.title}
          </h3>
          <p>{item.prompt}</p>
          <strong>{item.answer}</strong>
          <p>Referencia docente · {item.expected}</p>
          <div className="toolrow">
            <button disabled={task.busy} onClick={() => decide(item, true)}>
              Aceptar
            </button>
            <button
              className="secondary"
              disabled={task.busy}
              onClick={() => decide(item, true, true)}
            >
              Aceptar y agregar variante
            </button>
            <button
              className="plain danger"
              disabled={task.busy}
              onClick={() => decide(item, false)}
            >
              Rechazar
            </button>
          </div>
        </div>
      ))}
      <hr />
      <h2>Salidas de la actividad</h2>
      <label className="check">
        <input
          type="checkbox"
          disabled={task.busy}
          checked={group.enforceExit || false}
          onChange={(e) => {
            const enforceExit = e.target.checked;
            void task.run(async () => {
              await post(base + "/policy", { enforceExit });
              reload();
            });
          }}
        />
        Reiniciar el intento si el alumno sale o cambia de pestaña
      </label>
      <p>
        El alumno verá una advertencia antes de comenzar. Una salida detectada
        puede deberse a una llamada o al sistema del teléfono. Revisá las
        incidencias antes de sacar conclusiones.
      </p>
      {log.items?.map((x) => (
        <div key={x.attemptId} className="row spread">
          <div>
            <strong>
              {x.displayName} · {x.title}
            </strong>
            <p>
              {x.reason} · {pretty(x.occurredAt)}
            </p>
          </div>
          {x.reviewed ? (
            <span className="pill green">Revisada</span>
          ) : (
            <button
              className="secondary"
              disabled={task.busy}
              onClick={() =>
                task.run(async () => {
                  await post("teacher/incidents/" + x.attemptId + "/resolve");
                  log.refresh();
                })
              }
            >
              Marcar revisada
            </button>
          )}
        </div>
      ))}
      {!log.items?.length && <small>No hay incidencias registradas.</small>}
    </section>
  );
}
export function Reports({ group }: { group: Group }) {
  const [block, setBlock] = useState(group.activeBlock || 1);
  const title = group.blocks?.find((b) => b.number === block)?.title;
  const path = "teacher/groups/" + group.id + "/blocks/" + block + "/report";
  const [data, setData] = useState<Stats>(),
    [error, fail] = useState(""),
    [rev, reload] = useState(0);
  useEffect(() => {
    const ctl = new AbortController();
    fail("");
    get<Stats>(path, { signal: ctl.signal })
      .then((d) => {
        if (!ctl.signal.aborted) setData(d);
      })
      .catch((e) => {
        if (!ctl.signal.aborted) fail(message(e));
      });
    return () => ctl.abort();
  }, [path, rev]);
  return (
    <div className="stack">
      <div className="heading hide-print">
        <label>
          Resultados por bloque
          <select
            value={block}
            onChange={(e) => {
              setData(undefined);
              setBlock(+e.target.value);
            }}
          >
            {group.blocks?.map((b) => (
              <option value={b.number} key={b.number}>
                {b.title}
              </option>
            ))}
          </select>
        </label>
        <Reload loading={!data && !error} refresh={() => reload(rev + 1)} />
      </div>
      <ErrorText error={error} />
      {!data && !error && <p role="status">Consultando resultados…</p>}
      {data && (
        <Report
          key={block}
          path={path}
          name={group.name + " · " + title}
          data={data}
          reload={() => reload((i) => i + 1)}
        />
      )}
    </div>
  );
}
function Report({
  data,
  name,
  path,
  reload,
}: {
  data: Stats;
  name: string;
  path: string;
  reload: () => void;
}) {
  const [filter, select] = useState(0),
    [plan, setPlan] = useState({ ...data.plan, text: data.plan.text || "" }),
    [notice, notify] = useState("");
  const task = useTask();
  const rows = data.exams.filter((e) => !filter || e.studentId === filter);
  const unique = new Map<string, Test[]>();
  rows.forEach((e) => {
    const key = e.studentId + "." + e.lessonId;
    unique.set(key, [...(unique.get(key) || []), e]);
  });
  const histories = Array.from(unique.values());
  const students = data.students.filter(
    (s) => !filter || s.studentId === filter,
  );
  const people = new Map(data.students.map((s) => [s.studentId, s.name]));
  const priority = (t: Topic) =>
    plan.requestWeight * t.requests + plan.errorWeight * t.firstErrors;
  const topics = data.topics
    .slice()
    .sort((a, b) => priority(b) - priority(a) || b.errors - a.errors);
  function generate() {
    const chosen = topics.filter((t) => priority(t) > 0).slice(0, 5);
    const days = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes"];
    if (plan.text.trim() && !confirm("¿Reemplazar el texto del plan?")) return;
    setPlan({
      ...plan,
      text: chosen
        .map(
          (t, i) =>
            days[i] +
            " · " +
            t.topic +
            "\n" +
            t.firstErrors +
            " con errores en el primer intento y " +
            t.requests +
            " solicitudes pendientes.\n" +
            (t.mostMissed
              ? "Revisar en parejas «" + t.mostMissed + "»."
              : "Resolver dudas en grupo.") +
            " Cerrar con dos ejemplos nuevos.",
        )
        .join("\n\n"),
    });
    notify("");
  }
  return (
    <>
      <section className="card stack hide-print">
        <div className="heading">
          <h2>Rendimiento</h2>
          <select
            aria-label="Filtrar alumno"
            className="compact"
            value={filter}
            onChange={(e) => select(+e.target.value)}
          >
            <option value="0">Toda la clase</option>
            {data.students.map((s) => (
              <option key={s.studentId} value={s.studentId}>
                {s.name}
              </option>
            ))}
          </select>
        </div>
        <div className="metrics">
          {[
            ["Promedio", mean(rows)],
            ["Primer intento", mean(histories.map((a) => a[0]))],
            ["Último intento", mean(histories.map((a) => a.at(-1)!))],
            ["Evaluaciones", rows.length],
            ["Refuerzos", students.reduce((n, s) => n + s.reinforcements, 0)],
            [
              "Tiempo activo",
              Math.floor(students.reduce((n, s) => n + s.seconds, 0) / 60) +
                " min",
            ],
          ].map(([label, value]) => (
            <div key={label}>
              <small>{label}</small>
              <strong>{value}</strong>
            </div>
          ))}
        </div>
        <small>
          Se cuentan las evaluaciones calificadas, incluidas las de sesiones
          archivadas. Tiempo estimado por actividad visible, en intervalos de 20
          segundos.
        </small>
        <details>
          <summary>Historial de notas · {rows.length}</summary>
          {rows.toReversed().map((x, i) => (
            <div className="row spread" key={i}>
              <div>
                <strong>
                  {people.get(x.studentId)} · {x.title}
                </strong>
                <small>
                  Versión {x.version} · {pretty(x.date)}
                </small>
              </div>
              <span>
                {x.correct}/{x.total} · {mean([x])}
              </span>
            </div>
          ))}
        </details>
      </section>
      <section className="card stack hide-print">
        <h2>Temas de la clase</h2>
        <p>
          Priorizá los errores del primer intento y las solicitudes pendientes.
          Cada columna cuenta alumnos distintos. «Unión» cuenta una vez a quien
          tuvo errores en cualquier intento y también pidió ayuda.
        </p>
        <div className="pair">
          {(
            [
              ["errorWeight", "Peso de los errores iniciales"],
              ["requestWeight", "Peso de las solicitudes"],
            ] as const
          ).map(([k, v]) => (
            <label key={k}>
              {v}
              <input
                type="number"
                min={0}
                max={100}
                value={plan[k]}
                onChange={(e) =>
                  setPlan({
                    ...plan,
                    [k]: Math.max(
                      0,
                      Math.min(100, Math.floor(+e.target.value)),
                    ),
                  })
                }
              />
            </label>
          ))}
        </div>
        {topics.length ? (
          <div className="scroll-table">
            <table>
              <thead>
                <tr>
                  <th>Tema</th>
                  <th>Evaluados</th>
                  <th>Fallo inicial</th>
                  <th>Con errores</th>
                  <th>Piden repaso</th>
                  <th>Unión</th>
                  <th>Puntos</th>
                </tr>
              </thead>
              <tbody>
                {topics.map((t) => (
                  <tr key={t.topic}>
                    <td>
                      <strong>{t.topic}</strong>
                      {t.mostMissed && (
                        <details>
                          <summary>{t.mistakes} errores</summary>
                          <small>Pregunta más fallada · {t.mostMissed}</small>
                        </details>
                      )}
                    </td>
                    <td>{t.students}</td>
                    <td>{t.firstErrors}</td>
                    <td>{t.errors}</td>
                    <td>{t.requests}</td>
                    <td>{t.combined}</td>
                    <td>{priority(t)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p>Los temas aparecerán al recibir exámenes o solicitudes.</p>
        )}
      </section>
      <section className="card stack printable">
        <h2>Semana de repaso</h2>
        <p>{name}</p>
        <div className="toolrow hide-print">
          <button
            className="secondary"
            disabled={!topics.some((t) => priority(t) > 0)}
            onClick={generate}
          >
            <ClipboardList size={17} />
            Generar plan
          </button>
          <button
            className="secondary"
            disabled={!plan.text.trim()}
            onClick={() => window.print()}
          >
            <Printer size={17} />
            Imprimir
          </button>
        </div>
        <textarea
          className="hide-print"
          aria-label="Plan editable"
          rows={9}
          maxLength={12000}
          placeholder="Escribí tu plan o generá uno a partir de los resultados."
          value={plan.text}
          onChange={(e) => {
            setPlan({ ...plan, text: e.target.value });
            notify("");
          }}
        />
        <p className="only-print">{plan.text}</p>
        <button
          disabled={task.busy}
          className="hide-print"
          onClick={() =>
            task.run(async () => {
              await post(path + "/plan", plan);
              notify("Plan y pesos guardados.");
            })
          }
        >
          <Save size={17} />
          Guardar plan
        </button>
        {notice && <Success>{notice}</Success>}
        <ErrorText error={task.error} />
      </section>
      <section className="card stack hide-print">
        <h2>Exámenes presenciales</h2>
        {data.students.length > 0 && (
          <form
            className="toolrow"
            onSubmit={(e) => {
              e.preventDefault();
              const form = e.currentTarget;
              const f = Object.fromEntries(new FormData(form));
              void task.run(async () => {
                await post(path + "/written", {
                  studentId: Number(f.studentId),
                  title: f.title,
                  grade: Number(f.grade),
                });
                form.reset();
                reload();
              });
            }}
          >
            <label>
              Alumno
              <select name="studentId" required>
                {data.students.map((s) => (
                  <option key={s.studentId} value={s.studentId}>
                    {s.name}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Examen
              <input required name="title" maxLength={100} />
            </label>
            <label>
              Nota sobre 100
              <input
                type="number"
                min={0}
                max={100}
                step=".01"
                name="grade"
                required
              />
            </label>
            <button disabled={task.busy}>Registrar nota</button>
          </form>
        )}
        {data.written
          .filter((x) => !filter || x.studentId === filter)
          .map((x, i) => (
            <div key={i} className="row spread">
              <div>
                <strong>
                  {people.get(x.studentId)} · {x.title}
                </strong>
                <small>{pretty(x.date)}</small>
              </div>
              <strong>{x.grade} %</strong>
            </div>
          ))}
      </section>
    </>
  );
}
