import { useEffect, useRef, useState } from "react";
import { Upload } from "tus-js-client";
import { FileVideo, UploadCloud } from "lucide-react";
import { get, post, useTask, useList, ApiError } from "./api";
import { ErrorText, Modal, Success } from "./ui";
export type Clip = {
  id: string;
  provider: "LOCAL" | "BUNNY";
  name: string;
  url: string | null;
  state: string;
  live: boolean;
  watched: boolean;
  size: number;
  uploaded: number;
};
type Ticket = {
  id: string;
  provider: string;
  headers: Record<string, string>;
  offset: number;
};
const stat: Record<string, string> = {
  READY: "Listo para revisar",
  PROCESSING: "Procesando",
  UPLOADING: "Carga pendiente",
  FAILED: "Falló el procesamiento",
};
export function Player({
  clip,
  onEnded,
}: {
  clip: Clip;
  onEnded?: () => void;
}) {
  if (!clip.url) return null;
  return clip.provider === "LOCAL" ? (
    <video
      className="player"
      controls
      playsInline
      controlsList="nodownload"
      src={clip.url}
      preload="metadata"
      onEnded={onEnded}
    />
  ) : (
    <iframe
      className="player"
      src={clip.url}
      title="Video introductorio"
      allow="fullscreen; picture-in-picture"
      allowFullScreen
    />
  );
}

async function fingerprint(file: File) {
  const sample = new Blob([
    file.name,
    String(file.size),
    String(file.lastModified),
    file.slice(0, 65536),
    file.slice(-65536),
  ]);
  const hash = await crypto.subtle.digest(
    "SHA-256",
    await sample.arrayBuffer(),
  );
  return Array.from(new Uint8Array(hash), (x) =>
    x.toString(16).padStart(2, "0"),
  ).join("");
}
function bunnyUpload(
  file: File,
  t: Ticket,
  signal: AbortSignal,
  onProgress: (offset: number) => void,
) {
  return new Promise<void>((resolve, reject) => {
    const upload = new Upload(file, {
      endpoint: "https://video.bunnycdn.com/tusupload",
      headers: t.headers,
      chunkSize: 8 * 1024 * 1024,
      metadata: { title: t.id, filetype: "video/mp4" },
      fingerprint: async () => "yeff-upload-" + t.id,
      retryDelays: [0, 2000, 5000, 12000],
      removeFingerprintOnSuccess: true,
      onProgress,
      onError: () =>
        reject(
          new ApiError(
            502,
            "Carga interrumpida. Elegí el mismo archivo para reanudar.",
          ),
        ),
      onSuccess: () => resolve(),
    });
    signal.addEventListener(
      "abort",
      () => {
        void upload.abort();
        reject(
          new ApiError(
            0,
            "Carga pausada. Elegí el mismo archivo para continuar.",
          ),
        );
      },
      { once: true },
    );
    void upload
      .findPreviousUploads()
      .then((previous) => {
        if (signal.aborted) return;
        const valid = previous.find((x) =>
          x.uploadUrl?.startsWith("https://video.bunnycdn.com/"),
        );
        if (valid) upload.resumeFromPreviousUpload(valid);
        upload.start();
      })
      .catch(reject);
  });
}

export function VideoAdmin({
  lesson,
  close,
}: {
  lesson: number;
  close: () => void;
}) {
  const path = "teacher/lessons/" + lesson + "/video";
  const list = useList<Clip>(path),
    task = useTask();
  const [pct, progress] = useState<number>(),
    [message, notify] = useState("");
  const abort = useRef<AbortController | undefined>(undefined);
  useEffect(() => () => abort.current?.abort(), []);
  const pending = list.items?.find((c) => c.state === "PROCESSING");
  useEffect(() => {
    if (!pending) return;
    const timer = setTimeout(() => {
      void post(path + "/" + pending.id + "/sync")
        .then(list.refresh)
        .catch(() =>
          notify("No se pudo confirmar el estado. Pulsá Actualizar."),
        );
    }, 7000);
    return () => clearTimeout(timer);
  }, [pending]);
  async function upload(file: File) {
    if (!/\.mp4$/i.test(file.name) || file.size > 4294967296 || file.size < 16)
      throw new ApiError(400, "Seleccioná un MP4 válido de hasta 4 GB.");
    const header = new TextDecoder().decode(
      await file.slice(4, 8).arrayBuffer(),
    );
    if (header !== "ftyp")
      throw new ApiError(400, "El archivo no tiene una cabecera MP4.");
    abort.current = new AbortController();
    const signal = abort.current.signal;
    notify("");
    progress(0);
    try {
      const t = await post<Ticket>(path + "/init", {
        name: file.name,
        size: file.size,
        fingerprint: await fingerprint(file),
      });
      const url = path + "/" + t.id;
      const onProgress = (value: number) =>
        progress(Math.floor((value * 100) / file.size));
      if (t.provider === "BUNNY") {
        if (signal.aborted) throw new ApiError(0, "Carga pausada.");
        await bunnyUpload(file, t, signal, onProgress);
        await post(url + "/sync");
      } else {
        let offset = t.offset;
        const token = await get<{ headerName: string; token: string }>(
          "auth/csrf",
        );
        while (offset < file.size) {
          if (signal.aborted)
            throw new ApiError(
              0,
              "Carga pausada. Seleccioná el mismo archivo para continuar.",
            );
          const next = await get<{ offset: number }>(
            url + "/part?offset=" + offset,
            {
              method: "POST",
              headers: {
                [token.headerName]: token.token,
                "Content-Type": "application/octet-stream",
              },
              body: file.slice(offset, offset + 4194304),
            },
          );
          offset = next.offset;
          onProgress(offset);
        }
      }
      notify("Carga recibida. Revisá la vista previa antes de publicar.");
    } finally {
      list.refresh();
      progress(undefined);
    }
  }
  return (
    <Modal title="Video introductorio" wide busy={task.busy} close={close}>
      <div className="stack">
        <p>
          Seleccioná un MP4 con video H.264 y audio AAC. Para retomar una carga,
          elegí el mismo archivo. El video anterior seguirá disponible hasta
          publicar el nuevo.
        </p>
        <label>
          <span>
            <UploadCloud size={17} /> Subir o reemplazar
          </span>
          <input
            type="file"
            accept="video/mp4,.mp4"
            disabled={task.busy}
            onChange={(e) => {
              const f = e.target.files?.[0];
              e.target.value = "";
              if (f) void task.run(() => upload(f));
            }}
          />
        </label>
        {pct != null && (
          <div className="row spread">
            <progress value={pct} max={100} /> {pct} %{" "}
            <button
              onClick={() => abort.current?.abort()}
              className="secondary"
            >
              Pausar
            </button>
          </div>
        )}
        {message && <Success>{message}</Success>}
        <ErrorText error={list.error || task.error} />
        {list.items?.map((clip) => (
          <section key={clip.id} className="stack video-record">
            <h3>
              <FileVideo size={18} /> {clip.name}
            </h3>
            <p>
              {clip.live ? "Publicado" : stat[clip.state]} ·{" "}
              {clip.provider === "LOCAL"
                ? "Almacenamiento local"
                : "Bunny Stream"}{" "}
              · {(clip.size / 1048576).toFixed(1)} MB
            </p>
            <Player clip={clip} />
            {!clip.live && clip.url && (
              <button
                disabled={task.busy}
                onClick={() =>
                  task.run(async () => {
                    await post(path + "/" + clip.id + "/publish");
                    notify("Video publicado.");
                    list.refresh();
                  })
                }
              >
                Publicar video
              </button>
            )}
            {clip.provider === "BUNNY" && clip.state === "PROCESSING" && (
              <button
                disabled={task.busy}
                onClick={() =>
                  task.run(async () => {
                    await post(path + "/" + clip.id + "/sync");
                    list.refresh();
                  })
                }
              >
                Actualizar
              </button>
            )}
          </section>
        ))}
      </div>
    </Modal>
  );
}
