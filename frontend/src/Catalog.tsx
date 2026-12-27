import { useState } from "react";
import {
  ArrowDown,
  ArrowUp,
  BookCopy,
  ClipboardPlus,
  FileUp,
  Film,
  PenLine,
  Plus,
} from "lucide-react";
import { parse } from "papaparse";
import { ApiError, get, post, useList, useTask } from "./api";
import { ErrorText, Modal, Success } from "./ui";
import type { Catalog, Draft, Group } from "./domain";
import { Editor } from "./Editor";
import { VideoAdmin } from "./Video";

type Props = { group: Group; groups: Group[]; refresh: () => void };
type Action =
  | { kind: "editor"; id?: number; draft?: Draft }
  | { kind: "video" | "copy"; id: number }
  | { kind: "name" | "rename" | "import" };
export const blockPath = (group: number, n: number) =>
  "teacher/groups/" + group + "/blocks/" + n;
const pathOf = (id: number) => "teacher/lessons/" + id;

export function CatalogPanel({ group, groups, refresh }: Props) {
  const [number, select] = useState(group.activeBlock || 1);
  const [modal, open] = useState<Action>(),
    [notice, notify] = useState("");
  const close = () => open(undefined);
  const current = group.blocks?.find((b) => b.number === number);
  const path = blockPath(group.id, number);
  const list = useList<Catalog>(path + "/lessons");
  const task = useTask();
  const entries = list.items || [];
  const full = entries.length >= 30;
  function done(message = "Cambios guardados.") {
    close();
    notify(message);
    list.refresh();
    refresh();
  }
  function mutate(path: string, body?: unknown) {
    void task.run(async () => {
      await post(path, body);
      done();
    });
  }
  const disabled = task.busy || list.loading;
  return (
    <section className="card stack">
      <div className="heading">
        <h2>Bloques y sesiones</h2>
        <button className="secondary" onClick={() => open({ kind: "name" })}>
          <Plus size={17} />
          Crear bloque
        </button>
      </div>
      <div className="toolrow">
        <label>
          Bloque que estás editando
          <select
            value={number}
            onChange={(e) => {
              select(+e.target.value);
              notify("");
            }}
          >
            {group.blocks?.map((b) => (
              <option value={b.number} key={b.number}>
                {b.title}
                {b.archived
                  ? " · Archivado"
                  : b.number === group.activeBlock
                    ? " · Activo"
                    : ""}
              </option>
            ))}
          </select>
        </label>
        {current?.archived ? (
          <button onClick={() => mutate(path + "/restore")}>
            Restaurar bloque
          </button>
        ) : (
          <>
            <button
              className="secondary"
              onClick={() => open({ kind: "rename" })}
            >
              Renombrar
            </button>
            {group.activeBlock !== number && (
              <>
                <button
                  onClick={() => {
                    if (
                      confirm(
                        "La clase dejará de ver el bloque anterior. Se conservarán los resultados. ¿Activar este bloque?",
                      )
                    )
                      mutate(path + "/activate");
                  }}
                >
                  Activar bloque
                </button>
                <button
                  className="plain"
                  onClick={() => mutate(path + "/archive")}
                >
                  Archivar bloque
                </button>
              </>
            )}
          </>
        )}
      </div>
      {!current?.archived && (
        <div className="heading">
          <p>{entries.length} de 30 posiciones utilizadas</p>
          <div className="toolrow">
            <button
              className="secondary"
              disabled={full || disabled}
              onClick={() => open({ kind: "import" })}
            >
              <FileUp size={17} />
              Importar
            </button>
            <button
              disabled={full || disabled}
              onClick={() => open({ kind: "editor" })}
            >
              <ClipboardPlus size={18} />
              Nueva sesión
            </button>
          </div>
        </div>
      )}
      <ErrorText error={list.error || task.error} />
      {notice && <Success>{notice}</Success>}
      {!entries.length && !list.loading && (
        <p>
          Creá una sesión, elegí la plantilla de saludos o importá tu bloque.
        </p>
      )}
      <div>
        {entries.map((l) => {
          const base = pathOf(l.id);
          return (
            <article key={l.id} className="record">
              <div className="who">
                <div className="tile">
                  {String(l.position).padStart(2, "0")}
                </div>
                <div>
                  <h3>{l.title}</h3>
                  <small>
                    {l.archived
                      ? "Archivada"
                      : l.version
                        ? "Publicada · versión " + l.version
                        : "Borrador"}
                    {l.hasDraft && l.version > 0 ? " · Cambios pendientes" : ""}
                  </small>
                </div>
              </div>
              {!current?.archived && (
                <div className="toolrow">
                  {l.archived ? (
                    <button
                      disabled={disabled}
                      onClick={() => mutate(base + "/restore")}
                    >
                      Restaurar
                    </button>
                  ) : (
                    <>
                      <button
                        className="plain"
                        disabled={disabled}
                        onClick={() =>
                          task.run(async () =>
                            open({
                              kind: "editor",
                              id: l.id,
                              draft: await get<Draft>(base + "/draft"),
                            }),
                          )
                        }
                      >
                        <PenLine size={16} />
                        Editar
                      </button>
                      <button
                        className="plain"
                        onClick={() => open({ kind: "video", id: l.id })}
                      >
                        <Film size={16} />
                        Video
                      </button>
                      <button
                        className="plain"
                        onClick={() => open({ kind: "copy", id: l.id })}
                      >
                        <BookCopy size={16} />
                        Duplicar
                      </button>
                      <button
                        disabled={disabled || l.position === 1}
                        className="secondary icon"
                        title="Subir sesión"
                        aria-label="Subir sesión"
                        onClick={() =>
                          mutate(base + "/move", { position: l.position - 1 })
                        }
                      >
                        <ArrowUp size={17} />
                      </button>
                      <button
                        disabled={disabled || l.position === entries.length}
                        className="secondary icon"
                        title="Bajar sesión"
                        aria-label="Bajar sesión"
                        onClick={() =>
                          mutate(base + "/move", { position: l.position + 1 })
                        }
                      >
                        <ArrowDown size={17} />
                      </button>
                      <button
                        disabled={disabled}
                        className="plain danger"
                        onClick={() => {
                          if (
                            confirm(
                              "¿Ocultar esta sesión a los alumnos? El historial se conservará.",
                            )
                          )
                            mutate(base + "/archive");
                        }}
                      >
                        Archivar
                      </button>
                    </>
                  )}
                </div>
              )}
            </article>
          );
        })}
      </div>
      {(modal?.kind === "name" || modal?.kind === "rename") && (
        <Modal
          title={modal.kind === "name" ? "Crear bloque" : "Renombrar bloque"}
          close={close}
          busy={task.busy}
        >
          <form
            className="stack"
            onSubmit={(e) => {
              e.preventDefault();
              mutate(
                modal.kind === "name"
                  ? "teacher/groups/" + group.id + "/blocks"
                  : path + "/rename",
                Object.fromEntries(new FormData(e.currentTarget)),
              );
            }}
          >
            <label>
              Nombre del bloque
              <input
                name="title"
                maxLength={100}
                required
                defaultValue={modal.kind === "rename" ? current?.title : ""}
              />
            </label>
            <ErrorText error={task.error} />
            <button disabled={task.busy}>Guardar</button>
          </form>
        </Modal>
      )}
      {modal?.kind === "copy" && (
        <Modal title="Duplicar como borrador" close={close} busy={task.busy}>
          <form
            className="stack"
            onSubmit={(e) => {
              e.preventDefault();
              const [groupId, blockNo] = String(
                new FormData(e.currentTarget).get("destination"),
              )
                .split("/")
                .map(Number);
              mutate(pathOf(modal.id) + "/duplicate", { groupId, blockNo });
            }}
          >
            <label>
              Clase y bloque de destino
              <select required name="destination">
                {groups.flatMap((g) =>
                  g.blocks
                    ?.filter((b) => !b.archived)
                    .map((b) => (
                      <option
                        key={g.id + "-" + b.number}
                        value={g.id + "/" + b.number}
                      >
                        {g.name} · {b.title}
                      </option>
                    )),
                )}
              </select>
            </label>
            <p>
              Se copia el contenido editable. Los videos y resultados quedan en
              la sesión original.
            </p>
            <ErrorText error={task.error} />
            <button disabled={task.busy}>Duplicar sesión</button>
          </form>
        </Modal>
      )}
      {modal?.kind === "editor" && (
        <Editor
          group={group}
          blockNo={number}
          originalId={modal.id}
          initialDraft={modal.draft}
          close={close}
          done={done}
        />
      )}
      {modal?.kind === "video" && (
        <VideoAdmin lesson={modal.id} close={close} />
      )}
      {modal?.kind === "import" && (
        <ImportBatch
          path={path}
          free={30 - entries.length}
          close={close}
          done={done}
        />
      )}
    </section>
  );
}

export function readBatch(text: string, csv: boolean): Draft[] {
  let lessons: Draft[];
  if (csv) {
    const parsed = parse<Record<string, string>>(text, {
      header: true,
      skipEmptyLines: "greedy",
      transformHeader: (h) => h.trim().toLowerCase(),
    });
    if (parsed.errors.length)
      throw new ApiError(
        400,
        "Revisá las columnas, las comillas y el separador del CSV.",
      );
    const all = new Map<string, Draft>();
    for (const row of parsed.data) {
      const { sesion, tema, consigna, respuestas, explicacion, cantidad } = row;
      if (
        ![sesion, tema, consigna, respuestas, explicacion].every((x) =>
          x?.trim(),
        )
      )
        throw new ApiError(400, "Faltan columnas o datos en el CSV.");
      const lesson = all.get(sesion) ?? {
        title: sesion,
        questionsPerAttempt: Number(cantidad || 1),
        questions: [] as Draft["questions"],
      };
      lesson.questions.push({
        prompt: consigna,
        topic: tema,
        explanation: explicacion,
        answers: respuestas.split("|").map((x) => x.trim()),
        difficulty: 1,
      });
      all.set(sesion, lesson);
    }
    lessons = [...all.values()];
  } else {
    try {
      lessons = JSON.parse(text);
    } catch {
      throw new ApiError(
        400,
        "El JSON no se puede leer. Revisá que sea una lista de sesiones.",
      );
    }
  }
  if (
    !Array.isArray(lessons) ||
    !lessons.length ||
    lessons.some(
      (l) =>
        typeof l?.title !== "string" ||
        !Array.isArray(l.questions) ||
        l.questions.length > 200 ||
        (l.examQuestions?.length || 0) > 200,
    )
  )
    throw new ApiError(
      400,
      "Se espera una lista de sesiones con título y hasta 200 preguntas por banco.",
    );
  return lessons;
}

function ImportBatch({
  path,
  free,
  close,
  done,
}: {
  path: string;
  free: number;
  close: () => void;
  done: (msg: string) => void;
}) {
  const task = useTask(),
    [items, setItems] = useState<Draft[]>([]),
    [publish, setPublish] = useState(false);
  return (
    <Modal title="Importar sesiones" close={close} busy={task.busy}>
      <div className="stack">
        <p>
          Seleccioná el JSON privado del bloque o un archivo CSV. Las sesiones
          se agregan juntas y en orden.
        </p>
        <details>
          <summary>Formato CSV</summary>
          <p className="question">
            Usá una fila por pregunta y estas columnas en UTF-8, separadas por
            comas.{" "}
            <code>sesion,tema,consigna,respuestas,explicacion,cantidad</code>.
            Separá variantes con | y repetí el mismo título para agrupar las
            preguntas.
          </p>
        </details>
        <input
          aria-label="Archivo de sesiones"
          type="file"
          accept=".csv,.json"
          disabled={task.busy}
          onChange={(e) => {
            const file = e.target.files?.[0];
            setItems([]);
            if (file)
              void task.run(async () => {
                if (file.size > 12000000)
                  throw new ApiError(400, "El archivo supera los 12 MB.");
                const parsed = readBatch(
                  await file.text(),
                  /\.csv$/i.test(file.name),
                );
                if (parsed.length > free)
                  throw new ApiError(
                    400,
                    "Quedan " +
                      free +
                      " posiciones. Elegí otro bloque o un archivo más pequeño.",
                  );
                setItems(parsed);
              });
          }}
        />
        {items.length > 0 && (
          <>
            <details>
              <summary>{items.length} sesiones listas para revisar</summary>
              <ol>
                {items.map((l, i) => (
                  <li key={i}>{l.title}</li>
                ))}
              </ol>
            </details>
            <label className="check">
              <input
                type="checkbox"
                checked={publish}
                onChange={(e) => setPublish(e.target.checked)}
              />
              Publicar al importar
            </label>
          </>
        )}
        <ErrorText error={task.error} />
        <button
          disabled={!items.length || task.busy}
          onClick={() =>
            task.run(async () => {
              await post(path + "/import", { lessons: items, publish });
              done(
                items.length +
                  " sesiones " +
                  (publish ? "publicadas." : "guardadas como borradores."),
              );
            })
          }
        >
          {task.busy
            ? "Procesando…"
            : publish
              ? "Importar y publicar"
              : "Guardar como borradores"}
        </button>
      </div>
    </Modal>
  );
}
