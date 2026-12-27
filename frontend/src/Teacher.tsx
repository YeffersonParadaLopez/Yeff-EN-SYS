import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  BookOpen,
  Check,
  ChevronRight,
  MessagesSquare,
  Plus,
  UserPlus,
  Users,
} from "lucide-react";
import { post, useList, useTask } from "./api";
import {
  Empty,
  ErrorText,
  Modal,
  Password,
  Reload,
  Score,
  Success,
} from "./ui";
import type { Group, Student } from "./domain";
import { Editor } from "./Editor";

type Dialog = "group" | "student" | "editor" | Student | null;
type Panel = "alumnos" | "sesiones" | "repasos";
export function Teacher() {
  const { items, error, loading, refresh } = useList<Group>("teacher/groups");
  const [modal, setModal] = useState<Dialog>(null),
    [notice, setNotice] = useState("");
  const [params, change] = useSearchParams();
  const selected = Number(params.get("clase"));
  const group = items?.find((g) => g.id === selected) ?? items?.at(-1);
  const panel = params.get("vista") || "alumnos";
  const close = () => setModal(null);
  function open(value: Dialog) {
    setNotice("");
    setModal(value);
  }
  function select(id: number | undefined, view: Panel = "alumnos") {
    change({ clase: String(id || 0), vista: view }, { replace: true });
    setNotice("");
  }
  function after(msg: string, view: Panel = "alumnos", newClass = false) {
    close();
    select(newClass ? 0 : group?.id, view);
    setNotice(msg);
    refresh();
  }
  const create = (
    <button onClick={() => open("group")}>
      <Plus size={19} />
      Crear clase
    </button>
  );
  return (
    <>
      <div className="heading">
        <h1>Mis clases</h1>
        <div className="actions">
          <Reload
            loading={loading}
            refresh={() => {
              setNotice("");
              refresh();
            }}
          />
          {group && create}
        </div>
      </div>
      <ErrorText error={error} />
      {notice && <Success>{notice}</Success>}
      {!items && !error && <p role="status">Buscando tus clases…</p>}
      {items && !group && (
        <section className="card">
          <Empty
            title="Creá tu primera clase"
            body="Después podés agregar alumnos y publicar la primera sesión."
          >
            {create}
          </Empty>
        </section>
      )}
      {group && (
        <>
          <section className="banner">
            <div>
              <label htmlFor="group">Clase activa</label>
              <select
                id="group"
                value={group.id}
                onChange={(e) => select(+e.target.value)}
              >
                {items?.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.name}
                  </option>
                ))}
              </select>
              <p>Bloque 1 · {group.lessons.length} de 30 sesiones publicadas</p>
            </div>
            <img src="/plane.svg" alt="" />
          </section>
          <div className="tabs" aria-label="Secciones de la clase">
            {(
              [
                ["alumnos", "Alumnos", Users, group.students.length],
                ["sesiones", "Sesiones", BookOpen, group.lessons.length],
                ["repasos", "Repasos", MessagesSquare, group.reviews.length],
              ] as const
            ).map(([id, title, Icon, count]) => (
              <button
                key={id}
                className="plain"
                aria-pressed={panel === id}
                onClick={() => select(group.id, id)}
              >
                <Icon size={18} />
                {title}
                <span>{count}</span>
              </button>
            ))}
          </div>
          {panel === "sesiones" ? (
            <section className="card">
              <div className="heading">
                <h2>Sesiones publicadas</h2>
                <button
                  disabled={group.lessons.length >= 30}
                  onClick={() => open("editor")}
                >
                  <Plus size={18} />
                  Nueva sesión
                </button>
              </div>
              {!group.lessons.length && (
                <p>
                  Creá preguntas o usá la plantilla de saludos y presentaciones.
                </p>
              )}
              {group.lessons.map((l) => (
                <div className="row" key={l.id}>
                  <div className="tile">
                    {String(l.position).padStart(2, "0")}
                  </div>
                  <div>
                    <h3>{l.title}</h3>
                    <p>
                      {l.questionCount} por intento · {l.bankSize} en el banco
                    </p>
                  </div>
                </div>
              ))}
            </section>
          ) : panel === "repasos" ? (
            <Reviews group={group} refresh={refresh} />
          ) : (
            <section className="card">
              <div className="heading">
                <h2>Progreso del bloque</h2>
                <button onClick={() => open("student")}>
                  <UserPlus size={18} />
                  Agregar alumno
                </button>
              </div>
              {!group.students.length && (
                <p>Agregá un alumno de prueba para ver sus resultados acá.</p>
              )}
              {group.students.length > 0 && (
                <div className="roster top-row">
                  <span>Alumno</span>
                  <span>Sesiones aprobadas</span>
                  <span>Última evaluación</span>
                </div>
              )}
              {group.students.map((s) => (
                <button
                  key={s.id}
                  className="roster row plain"
                  onClick={() => open(s)}
                >
                  <div className="who">
                    <b className="tile">
                      {s.displayName.charAt(0).toUpperCase()}
                    </b>
                    <div>
                      <strong>{s.displayName}</strong>
                      <small>@{s.username}</small>
                    </div>
                  </div>
                  <div className="bar">
                    <progress
                      max="30"
                      value={s.passed}
                      aria-label="Sesiones aprobadas"
                    />
                    <span>
                      {s.passed}/30 · {s.progress} %
                    </span>
                  </div>
                  <div>
                    {s.results.length ? (
                      <Score result={s.results.at(-1)!} />
                    ) : (
                      <small>Sin evaluar</small>
                    )}
                  </div>
                  <ChevronRight size={19} />
                </button>
              ))}
            </section>
          )}
        </>
      )}
      {modal === "group" && (
        <CreateForm
          close={close}
          done={() =>
            after("Clase creada. Ya podés inscribir alumnos.", "alumnos", true)
          }
        />
      )}
      {group && modal === "student" && (
        <CreateForm
          group={group}
          close={close}
          done={() => after("Alumno inscrito. Podés continuar en Sesiones.")}
        />
      )}
      {group && modal === "editor" && (
        <Editor
          group={group}
          close={close}
          done={() => after("Sesión publicada para tu clase.", "sesiones")}
        />
      )}
      {group && modal && typeof modal === "object" && (
        <Modal title={modal.displayName} close={close}>
          <p>
            {modal.passed} de 30 sesiones aprobadas · {modal.progress} % del
            bloque
          </p>
          <h3>Historial de evaluaciones</h3>
          {!modal.results.length && <p>Todavía no hay entregas.</p>}
          {modal.results.toReversed().map((r) => (
            <div className="row spread" key={r.attemptId}>
              <div>
                <strong>
                  {group.lessons.find((l) => l.id === r.lessonId)?.title}
                </strong>
                <small>
                  {r.correct} de {r.total} correctas
                </small>
              </div>
              <Score result={r} />
            </div>
          ))}
        </Modal>
      )}
    </>
  );
}

function CreateForm({
  group,
  close,
  done,
}: {
  group?: Group;
  close: () => void;
  done: () => void;
}) {
  const action = useTask();
  const title = group ? "Agregar alumno" : "Crear clase";
  return (
    <Modal title={title} close={close} busy={action.busy}>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault();
          const fields = Object.fromEntries(new FormData(e.currentTarget));
          void action.run(async () => {
            await post(
              "teacher/groups" + (group ? "/" + group.id + "/students" : ""),
              fields,
            );
            done();
          });
        }}
      >
        {group ? (
          <>
            <p>El alumno se inscribirá en {group.name}.</p>
            <label>
              Nombre del alumno
              <input
                name="displayName"
                required
                maxLength={80}
                placeholder="Ej. Alex"
              />
            </label>
            <label>
              Usuario
              <input
                name="username"
                required
                autoComplete="off"
                pattern="[a-zA-Z0-9._\-]{3,40}"
                maxLength={40}
                placeholder="Ej. alex01"
              />
              <small>
                Usá entre 3 y 40 letras sin tildes, números, puntos o guiones.
              </small>
            </label>
            <Password fresh label="Contraseña inicial" />
          </>
        ) : (
          <label>
            Nombre de la clase
            <input
              name="name"
              required
              maxLength={100}
              placeholder="Ej. Inglés de las 5 p. m."
            />
          </label>
        )}
        <ErrorText error={action.error} />
        <button disabled={action.busy}>
          {action.busy ? "Guardando…" : title}
        </button>
      </form>
    </Modal>
  );
}

function Reviews({ group, refresh }: { group: Group; refresh: () => void }) {
  const task = useTask();
  return (
    <section className="card">
      <h2>Repasos pendientes</h2>
      <p>Las solicitudes son voluntarias y no cambian la nota.</p>
      <ErrorText error={task.error} />
      {group.reviews.length === 0 && <p>No hay solicitudes pendientes.</p>}
      {Array.from(new Set(group.reviews.map((r) => r.topic))).map((topic) => {
        const rows = group.reviews.filter((r) => r.topic === topic);
        return (
          <div key={topic} className="review-block">
            <h3>
              {topic} · {rows.length}
            </h3>
            {rows.map((r) => (
              <div className="row spread" key={r.id}>
                <div>
                  <strong>{r.displayName}</strong>
                  <small>
                    {group.lessons.find((l) => l.id === r.lessonId)?.title}
                  </small>
                </div>
                <button
                  className="secondary"
                  disabled={task.busy}
                  onClick={() =>
                    task.run(async () => {
                      await post("teacher/reviews/" + r.id + "/resolve");
                      refresh();
                    })
                  }
                >
                  <Check size={18} />
                  Marcar atendida
                </button>
              </div>
            ))}
          </div>
        );
      })}
    </section>
  );
}
