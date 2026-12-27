import { useEffect, useRef, useState } from "react";

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}
export function message(e: unknown) {
  return e instanceof ApiError
    ? e.message
    : "No se pudo conectar. Revisá tu conexión e intentá de nuevo.";
}

export async function get<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch("/api/" + path, {
    credentials: "same-origin",
    cache: "no-store",
    ...init,
  });
  if (res.status === 204) return undefined as T;
  const data = await res.json().catch(() => null);
  if (res.status === 401 && !["auth/login", "auth/me"].includes(path))
    window.dispatchEvent(new Event("expired"));
  if (!res.ok || data == null)
    throw new ApiError(
      res.status,
      data?.message || "No se pudo completar la solicitud.",
    );
  return data as T;
}

export async function post<T = void>(path: string, body?: unknown) {
  const csrf = await get<{ token: string; headerName: string }>("auth/csrf");
  return get<T>(path, {
    method: "POST",
    headers: {
      [csrf.headerName]: csrf.token,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(body),
  });
}

// Una sola acción de escritura por formulario, incluso ante dos clics rápidos.
export function useTask() {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const running = useRef(false);
  async function run(action: () => Promise<void>) {
    if (running.current) return;
    running.current = true;
    setBusy(true);
    setError("");
    try {
      await action();
    } catch (e) {
      setError(message(e));
    } finally {
      running.current = false;
      setBusy(false);
    }
  }
  return { busy, error, run };
}

export function useList<T>(path: string) {
  const [items, setItems] = useState<T[]>(),
    [error, setError] = useState("");
  const [version, setVersion] = useState(0),
    [loading, setLoading] = useState(false);
  const refresh = () => setVersion((prev) => prev + 1);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    get<T[]>(path, { signal: controller.signal })
      .then((rows) => {
        if (!controller.signal.aborted) setItems(rows);
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(message(e));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [path, version]);
  return { items, error, refresh, loading };
}
