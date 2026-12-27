import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { ArrowRight, KeyRound, LogOut, UserRound } from "lucide-react";
import { ApiError, get, post, useTask, message } from "./api";
import { Brand, ErrorText, Modal, Password, Success } from "./ui";
import type { User } from "./domain";
import { Teacher } from "./Teacher";
import { Learner } from "./Learner";

export function Login({
  onLogin,
  info,
}: {
  onLogin: (u: User) => void;
  info: string;
}) {
  const action = useTask();
  return (
    <main className="entry">
      <section className="login">
        <div className="cover">
          <Brand />
          <img className="airplane" src="/plane.svg" alt="" />
          <div>
            <h2>
              Tu inglés,
              <br />
              clase a clase.
            </h2>
            <p>Practicá lo que aprendiste y seguí tu progreso.</p>
          </div>
        </div>
        <form
          className="access stack"
          onSubmit={(e) => {
            e.preventDefault();
            const fields = Object.fromEntries(new FormData(e.currentTarget));
            void action.run(async () =>
              onLogin(await post<User>("auth/login", fields)),
            );
          }}
        >
          <div className="welcome">
            <h1>Iniciar sesión</h1>
            <p>Ingresá con tu cuenta de la academia.</p>
          </div>
          {info && <Success>{info}</Success>}
          <div className="field">
            <label htmlFor="username">Usuario</label>
            <div className="input-icon">
              <UserRound size={19} />
              <input
                id="username"
                name="username"
                autoComplete="username"
                placeholder="Tu usuario"
                maxLength={40}
                required
              />
            </div>
          </div>
          <Password />
          <ErrorText error={action.error} />
          <button disabled={action.busy}>
            {action.busy ? "Ingresando…" : "Entrar"}
            <ArrowRight size={20} />
          </button>
          <p className="help">
            Si olvidaste tu contraseña, hablá con tu profesor.
          </p>
        </form>
      </section>
    </main>
  );
}

function Account({
  user,
  close,
  logout,
}: {
  user: User;
  close: () => void;
  logout: (msg?: string) => void;
}) {
  const action = useTask();
  return (
    <Modal title="Mi cuenta" close={close} busy={action.busy}>
      <p>
        {user.displayName} · @{user.username}
      </p>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault();
          const values = Object.fromEntries(new FormData(e.currentTarget));
          void action.run(async () => {
            await post("auth/password", values);
            logout("Contraseña actualizada. Volvé a ingresar.");
          });
        }}
      >
        <Password label="Contraseña actual" name="currentPassword" />
        <Password label="Nueva contraseña" name="newPassword" fresh />
        <ErrorText error={action.error} />
        <button disabled={action.busy}>
          <KeyRound size={18} />
          Cambiar contraseña
        </button>
        <button
          className="secondary"
          type="button"
          disabled={action.busy}
          onClick={() =>
            action.run(async () => {
              await post("auth/logout");
              logout();
            })
          }
        >
          <LogOut size={18} />
          Cerrar sesión
        </button>
      </form>
    </Modal>
  );
}

export function App() {
  const [user, setUser] = useState<User | null>(),
    [account, setAccount] = useState(false),
    [info, setInfo] = useState(""),
    [offline, setOffline] = useState("");
  const navigate = useNavigate();
  function logout(msg = "") {
    setInfo(msg);
    setUser(null);
    setAccount(false);
    navigate("/", { replace: true });
  }
  useEffect(() => {
    get<User>("auth/me")
      .then(setUser)
      .catch((e) => {
        if (e instanceof ApiError && e.status === 401) setUser(null);
        else setOffline(message(e));
      });
    const expire = () => logout("Tu sesión venció. Volvé a ingresar.");
    window.addEventListener("expired", expire);
    return () => window.removeEventListener("expired", expire);
  }, []);
  if (offline)
    return (
      <main className="entry">
        <div className="stack">
          <ErrorText error={offline} />
          <button onClick={() => window.location.reload()}>Reintentar</button>
        </div>
      </main>
    );
  if (user === undefined)
    return (
      <div className="entry" role="status">
        Abriendo la academia…
      </div>
    );
  if (!user)
    return (
      <Login
        info={info}
        onLogin={(u) => {
          setUser(u);
          navigate("/", { replace: true });
        }}
      />
    );
  return (
    <>
      <header className="top">
        <div className="wrap">
          <Brand />
          <div className="account">
            <span>{user.role === "TEACHER" ? "Profesor" : "Alumno"}</span>
            <button
              onClick={() => setAccount(true)}
              aria-label="Mi cuenta"
              className="avatar"
            >
              {user.displayName[0].toUpperCase()}
            </button>
          </div>
        </div>
      </header>
      <main className="wrap content">
        {user.role === "TEACHER" ? <Teacher /> : <Learner />}
      </main>
      {account && (
        <Account user={user} close={() => setAccount(false)} logout={logout} />
      )}
    </>
  );
}
