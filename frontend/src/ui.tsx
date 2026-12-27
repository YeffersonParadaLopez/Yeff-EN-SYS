import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import {
  CheckCircle2,
  CircleAlert,
  Eye,
  EyeOff,
  LockKeyhole,
  RefreshCw,
  X,
} from "lucide-react";
import { percent, type Result } from "./domain";

export function Brand() {
  return (
    <div className="brand">
      <img alt="" src="/yeff.svg" />
      Yeff
    </div>
  );
}
export function ErrorText({ error }: { error: string }) {
  return error ? (
    <div className="notice bad" role="alert">
      <CircleAlert size={18} />
      {error}
    </div>
  ) : null;
}
export function Success({ children }: { children: ReactNode }) {
  return (
    <div role="status" className="notice good">
      <CheckCircle2 size={18} />
      {children}
    </div>
  );
}
export function Password({
  label = "Contraseña",
  name = "password",
  fresh = false,
}: {
  label?: string;
  name?: string;
  fresh?: boolean;
}) {
  const [shown, setShown] = useState(false);
  const id = useId();
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <div className="input-icon">
        <LockKeyhole size={19} />
        <input
          id={id}
          name={name}
          type={shown ? "text" : "password"}
          placeholder={fresh ? "Mínimo 12 caracteres" : "Tu contraseña"}
          autoComplete={fresh ? "new-password" : "current-password"}
          required
          minLength={fresh ? 12 : 1}
          maxLength={128}
        />
        <button
          type="button"
          className="icon plain"
          aria-label={(shown ? "Ocultar " : "Mostrar ") + label.toLowerCase()}
          onClick={() => setShown(!shown)}
        >
          {shown ? <EyeOff size={19} /> : <Eye size={19} />}
        </button>
      </div>
    </div>
  );
}
export function Modal({
  title,
  close,
  children,
  wide = false,
  busy = false,
}: {
  title: string;
  close: () => void;
  children: ReactNode;
  wide?: boolean;
  busy?: boolean;
}) {
  const ref = useRef<HTMLDialogElement>(null),
    id = useId();
  useEffect(() => {
    const dialog = ref.current!;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return (
    <dialog
      className={wide ? "wide" : ""}
      ref={ref}
      aria-labelledby={id}
      onCancel={(e) => {
        e.preventDefault();
        if (!busy) close();
      }}
    >
      <div className="heading">
        <h2 id={id}>{title}</h2>
        <button
          className="plain icon"
          aria-label="Cerrar"
          disabled={busy}
          onClick={close}
        >
          <X />
        </button>
      </div>
      {children}
    </dialog>
  );
}
export function Reload({
  loading,
  refresh,
}: {
  loading: boolean;
  refresh: () => void;
}) {
  return (
    <button
      className="secondary icon"
      disabled={loading}
      aria-label="Actualizar"
      title="Actualizar"
      onClick={refresh}
    >
      <RefreshCw className={loading ? "spin" : ""} size={18} />
    </button>
  );
}
export function Score({ result }: { result: Result }) {
  return (
    <span className={"pill " + (result.passed ? "green" : "amber")}>
      {percent(result)} · {result.passed ? "Aprobada" : "Refuerzo"}
    </span>
  );
}
export function Empty({
  title,
  body,
  children,
}: {
  title: string;
  body: string;
  children?: ReactNode;
}) {
  return (
    <div className="empty">
      <img src="/plane.svg" alt="" />
      <h2>{title}</h2>
      <p>{body}</p>
      {children}
    </div>
  );
}
