import { useEffect, useRef, useState } from "react";
import { post, ApiError } from "./api";
export type Csrf = { headerName: string; token: string };
const key = "yeff.interrupted";
type Interruption = { id: number; reason: string };
function mark(event: Interruption) {
  try {
    sessionStorage.setItem(key, JSON.stringify(event));
  } catch {
    /* El navegador podría impedir guardar el reintento local. */
  }
}
function clear(id: number) {
  try {
    if (JSON.parse(sessionStorage.getItem(key) || "null")?.id === id)
      sessionStorage.removeItem(key);
  } catch {
    /* Sin almacenamiento privativo. */
  }
}
export async function resumeExit() {
  let event: Interruption;
  try {
    event = JSON.parse(sessionStorage.getItem(key) || "null");
  } catch {
    return;
  }
  if (!Number.isSafeInteger(event?.id)) return;
  try {
    await post("student/attempts/" + event.id + "/exit", {
      reason: event.reason,
    });
    clear(event.id);
  } catch (error) {
    if (error instanceof ApiError && [404, 409].includes(error.status))
      clear(event.id);
    else throw error;
  }
}
export function useGuard(
  id: number,
  strict: boolean,
  finished: boolean,
  csrf: Csrf,
) {
  const [state, change] = useState<"active" | "pending" | "failed" | "done">(
    "active",
  );
  const [offline, setOffline] = useState(!navigator.onLine);
  const sent = useRef(false);
  function exit(reason: string) {
    if (!strict || finished || sent.current) return;
    sent.current = true;
    change("pending");
    mark({ id, reason });
    void fetch("/api/student/attempts/" + id + "/exit", {
      method: "POST",
      keepalive: true,
      credentials: "same-origin",
      headers: {
        [csrf.headerName]: csrf.token,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ reason }),
    })
      .then((r) => {
        if (!r.ok && ![404, 409].includes(r.status)) throw Error();
        clear(id);
        change("done");
      })
      .catch(() => change("failed"));
  }
  useEffect(() => {
    if (finished) return;
    let lastAction = Date.now();
    const act = () => {
      lastAction = Date.now();
    };
    const offline = () => setOffline(true);
    const online = () => {
      setOffline(false);
      if (sent.current)
        void resumeExit()
          .then(() => change("done"))
          .catch(() => change("failed"));
    };
    const visibility = () => {
      if (document.hidden) exit("Página oculta o cambio de pestaña");
    };
    const page = () => exit("Salida o recarga de página");
    const pulse = () => {
      if (
        !document.hidden &&
        navigator.onLine &&
        !sent.current &&
        Date.now() - lastAction < 90000
      ) {
        void fetch("/api/student/attempts/" + id + "/study", {
          method: "POST",
          headers: { [csrf.headerName]: csrf.token },
        }).catch(() => {});
      }
    };
    pulse();
    const timer = window.setInterval(pulse, 20000);
    document.addEventListener("visibilitychange", visibility);
    window.addEventListener("pagehide", page);
    window.addEventListener("offline", offline);
    window.addEventListener("online", online);
    document.addEventListener("pointerdown", act);
    document.addEventListener("keydown", act);
    return () => {
      clearInterval(timer);
      document.removeEventListener("visibilitychange", visibility);
      window.removeEventListener("pagehide", page);
      window.removeEventListener("offline", offline);
      window.removeEventListener("online", online);
      document.removeEventListener("pointerdown", act);
      document.removeEventListener("keydown", act);
    };
  }, [finished, id, strict]);
  return {
    state,
    offline,
    exit,
    retry: async () => {
      change("pending");
      try {
        await resumeExit();
        change("done");
      } catch {
        change("failed");
      }
    },
  };
}
