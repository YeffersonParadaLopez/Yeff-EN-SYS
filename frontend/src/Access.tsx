import { useState } from "react";
import {
  History,
  KeyRound,
  LogOut,
  MonitorSmartphone,
  ShieldCheck,
  UserRound,
} from "lucide-react";
import { post, useList, useTask } from "./api";
import { ErrorText, Modal, Password, Reload, Success } from "./ui";
import "./access.css";

type Browser = {
  id: number;
  name: string;
  code: string;
  approved: boolean;
  requestedAt: string;
  expiresAt: string;
};
type Entry = {
  id: number;
  displayName: string;
  username: string;
  enabled: boolean;
  restricted: boolean;
  devices: Browser[];
};
type Event = { operation: string; actor: string | null; at: string };
type Action = keyof typeof actions;
type Decision = { action: Action; device?: Browser };
const actions = {
  SUSPEND: [
    "Suspender cuenta",
    "Se cerrarán todas las sesiones y se cancelarán las solicitudes pendientes. El progreso se conserva.",
  ],
  REACTIVATE: [
    "Reactivar cuenta",
    "El alumno podrá volver a entrar con su contraseña y las reglas de acceso vigentes.",
  ],
  CLOSE_SESSIONS: [
    "Cerrar sesiones",
    "Se cerrarán todas las sesiones del alumno. Podrá iniciar sesión otra vez.",
  ],
  RESET_PASSWORD: [
    "Restablecer contraseña",
    "Se cerrarán las sesiones y se borrarán las autorizaciones. Entregá la nueva contraseña en privado y pedile que la cambie.",
  ],
  ENABLE_CONTROL: [
    "Activar control",
    "Se cerrarán todas las sesiones. Autorizá un navegador antes de que el alumno vuelva a entrar.",
  ],
  DISABLE_CONTROL: [
    "Desactivar control",
    "Se cerrarán las sesiones y se borrarán las autorizaciones. El alumno podrá ingresar desde cualquier navegador con su contraseña.",
  ],
  APPROVE: [
    "Autorizar",
    "Compará el código con el que te muestra el alumno. Este navegador reemplazará al anterior, cerrará sus sesiones y cancelará otras solicitudes.",
  ],
  REJECT: [
    "Rechazar",
    "Se descartará esta solicitud. El alumno podrá enviar otra.",
  ],
  REVOKE: [
    "Revocar acceso",
    "Se cerrarán todas las sesiones. El alumno necesitará autorización para volver a ingresar.",
  ],
};
const events: Record<string, string> = {
  LOGIN: "Inicio de sesión",
  LOGIN_FAILED: "Intento de ingreso rechazado",
  LOGOUT: "Cierre de sesión",
  CHANGE_PASSWORD: "Cambio de contraseña",
  RESET_PASSWORD: "Contraseña restablecida",
  REQUEST: "Autorización solicitada",
  APPROVE: "Navegador autorizado",
  REJECT: "Solicitud rechazada",
  REVOKE: "Autorización revocada",
  ENABLE_CONTROL: "Control activado",
  DISABLE_CONTROL: "Control desactivado",
  CLOSE_SESSIONS: "Sesiones cerradas",
  SUSPEND: "Cuenta suspendida",
  REACTIVATE: "Cuenta reactivada",
};
function date(value: string) {
  return new Intl.DateTimeFormat("es-HN", {
    timeZone: "America/Tegucigalpa",
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

export function Access({ groupId }: { groupId: number }) {
  const path = "teacher/groups/" + groupId + "/access";
  const { items, loading, error, refresh } = useList<Entry>(path);
  const [selected, select] = useState<number>(),
    [own, setOwn] = useState(false);
  const [notice, setNotice] = useState("");
  const pending = (s: Entry) => s.devices.filter((d) => !d.approved).length;
  const accounts = items?.toSorted((a, b) => pending(b) - pending(a));
  const current = accounts?.find((a) => a.id === selected) ?? accounts?.[0];
  const total = accounts?.reduce((n, a) => n + pending(a), 0) ?? 0;
  return (
    <section className="card stack device-panel">
      <div className="heading">
        <div>
          <h2>Accesos</h2>
          <p>
            {total === 1
              ? "1 solicitud pendiente"
              : total + " solicitudes pendientes"}
          </p>
        </div>
        <div className="device-buttons">
          <button className="secondary" onClick={() => setOwn(true)}>
            <History size={18} />
            Mi actividad
          </button>
          <Reload
            loading={loading}
            refresh={() => {
              setNotice("");
              refresh();
            }}
          />
        </div>
      </div>
      <ErrorText error={error} />
      {notice && <Success>{notice}</Success>}
      {!items && !error && <p role="status">Cargando cuentas…</p>}
      {items?.length === 0 && (
        <p>
          Agregá un alumno en la pestaña Alumnos para administrar su acceso.
        </p>
      )}
      {current && (
        <>
          <label>
            Cuenta del alumno
            <select
              value={current.id}
              disabled={loading}
              onChange={(e) => {
                select(+e.target.value);
                setNotice("");
              }}
            >
              {accounts?.map((a) => (
                <option key={a.id} value={a.id}>
                  {pending(a) > 0 ? "● " : ""}
                  {a.displayName} · @{a.username}
                  {a.enabled ? "" : " · suspendida"}
                  {pending(a) > 0 ? " · " + pending(a) + " por revisar" : ""}
                </option>
              ))}
            </select>
          </label>
          <Account
            key={current.id}
            account={current}
            path={path + "/" + current.id}
            disabled={loading}
            done={(message) => {
              setNotice(message + " · @" + current.username);
              select(current.id);
              refresh();
            }}
          />
        </>
      )}
      {own && (
        <HistoryModal
          title="Mi actividad"
          close={() => setOwn(false)}
          path="teacher/access/events"
        />
      )}
    </section>
  );
}

function Account({
  account: a,
  path,
  disabled,
  done,
}: {
  account: Entry;
  path: string;
  disabled: boolean;
  done: (message: string) => void;
}) {
  const [change, setChange] = useState<Decision>();
  const [history, setHistory] = useState(false);
  const active = a.devices.find((browser) => browser.approved);
  const waiting = a.devices.filter((browser) => !browser.approved);
  return (
    <>
      <div className="device-section">
        <div className="device-header">
          <UserRound size={19} />
          <h3>Cuenta {a.enabled ? "activa" : "suspendida"}</h3>
        </div>
        <div className="device-buttons">
          <button className="secondary" onClick={() => setHistory(true)}>
            <History size={18} />
            Ver actividad
          </button>
          <button
            className="secondary"
            disabled={disabled}
            onClick={() => setChange({ action: "RESET_PASSWORD" })}
          >
            <KeyRound size={18} />
            Restablecer contraseña
          </button>
          <button
            className="secondary"
            disabled={!a.enabled || disabled}
            onClick={() => setChange({ action: "CLOSE_SESSIONS" })}
          >
            <LogOut size={18} />
            Cerrar sesiones
          </button>
          <button
            className={a.enabled ? "plain danger" : "secondary"}
            disabled={disabled}
            onClick={() =>
              setChange({ action: a.enabled ? "SUSPEND" : "REACTIVATE" })
            }
          >
            {a.enabled ? "Suspender cuenta" : "Reactivar cuenta"}
          </button>
        </div>
      </div>
      <div className="device-section">
        <div className="device-header">
          <MonitorSmartphone size={20} />
          <h3>Control por navegador</h3>
          <span className={"pill " + (a.restricted ? "green" : "amber")}>
            {a.restricted ? "Activo" : "Inactivo"}
          </span>
        </div>
        <p>
          {a.restricted
            ? "Solo el navegador autorizado puede entrar. Si el alumno cambia de navegador o borra las cookies, debe solicitar acceso de nuevo."
            : "El alumno puede ingresar desde cualquier navegador con su contraseña."}
        </p>
        {waiting.map((d) => (
          <div className="device-line pending-device" key={d.id}>
            <div>
              <small>Solicitud · {date(d.requestedAt)}</small>
              <strong>{d.name}</strong>
              <p>
                Código <b>{d.code}</b>
              </p>
            </div>
            <div className="device-buttons">
              <button
                disabled={disabled || !a.enabled}
                onClick={() => setChange({ action: "APPROVE", device: d })}
              >
                <ShieldCheck size={18} />
                {active ? "Reemplazar" : "Autorizar"}
              </button>
              <button
                className="secondary danger"
                disabled={disabled}
                onClick={() => setChange({ action: "REJECT", device: d })}
              >
                Rechazar
              </button>
            </div>
          </div>
        ))}
        {active && (
          <div className="device-line">
            <div>
              <small>Navegador autorizado</small>
              <strong>{active.name}</strong>
              <small>Vence el {date(active.expiresAt)}</small>
            </div>
            <button
              className="secondary danger"
              disabled={disabled}
              onClick={() => setChange({ action: "REVOKE", device: active })}
            >
              Revocar acceso
            </button>
          </div>
        )}
        {a.restricted && !active && waiting.length === 0 && (
          <small>
            Todavía no hay un navegador autorizado. Pedile al alumno que intente
            ingresar para enviar la solicitud.
          </small>
        )}
        <div>
          <button
            className="secondary"
            disabled={disabled}
            onClick={() =>
              setChange({
                action: a.restricted ? "DISABLE_CONTROL" : "ENABLE_CONTROL",
              })
            }
          >
            {a.restricted ? "Desactivar control" : "Activar control"}
          </button>
        </div>
      </div>
      {history && (
        <HistoryModal
          path={path + "/events"}
          title={"Actividad de " + a.displayName}
          close={() => setHistory(false)}
        />
      )}
      {change && (
        <Confirm
          decision={change}
          account={a}
          path={path}
          close={() => setChange(undefined)}
          done={() => {
            setChange(undefined);
            done(events[change.action]);
          }}
        />
      )}
    </>
  );
}

function Confirm({
  decision: { action, device },
  account,
  path,
  close,
  done,
}: {
  decision: Decision;
  account: Entry;
  path: string;
  close: () => void;
  done: () => void;
}) {
  const task = useTask();
  return (
    <Modal title={actions[action][0]} close={close} busy={task.busy}>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault();
          const form = new FormData(e.currentTarget);
          void task.run(async () => {
            await post(path, {
              action,
              deviceId: device?.id,
              ...Object.fromEntries(form),
            });
            done();
          });
        }}
      >
        <strong>
          {account.displayName} · @{account.username}
        </strong>
        {device && (
          <div className="device-line">
            <strong>{device.name}</strong>
            <b>{device.code}</b>
          </div>
        )}
        <p>{actions[action][1]}</p>
        {action === "RESET_PASSWORD" && (
          <Password fresh name="newPassword" label="Nueva contraseña" />
        )}
        <ErrorText error={task.error} />
        <div className="device-buttons">
          <button disabled={task.busy} type="submit">
            {task.busy ? "Guardando…" : "Confirmar"}
          </button>
          <button
            disabled={task.busy}
            type="button"
            className="secondary"
            onClick={close}
          >
            Cancelar
          </button>
        </div>
      </form>
    </Modal>
  );
}

function HistoryModal({
  path,
  title,
  close,
}: {
  path: string;
  title: string;
  close: () => void;
}) {
  const { items, error } = useList<Event>(path);
  return (
    <Modal title={title} close={close}>
      <p>Últimos 30 eventos · Hora de Honduras</p>
      <ErrorText error={error} />
      {!items && !error && <p role="status">Cargando actividad…</p>}
      {items?.length === 0 && <p>Todavía no hay actividad.</p>}
      {items?.map((event, i) => (
        <div className="device-event" key={i}>
          <strong>{events[event.operation] ?? event.operation}</strong>
          <small>
            {date(event.at)}
            {event.actor ? " · @" + event.actor : ""}
          </small>
        </div>
      ))}
    </Modal>
  );
}
