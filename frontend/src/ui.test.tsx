import { afterEach, it, expect, vi } from "vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { Login } from "./App";
import { Score, Password } from "./ui";
import { Editor } from "./Editor";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});
it("no muestra la contraseña inicial en texto visible por defecto", () => {
  render(<Password fresh />);
  const field = screen.getByLabelText("Contraseña") as HTMLInputElement;
  expect(field.type).toBe("password");
  expect(field.minLength).toBe(12);
  fireEvent.click(screen.getByRole("button", { name: "Mostrar contraseña" }));
  expect(field.type).toBe("text");
  fireEvent.click(screen.getByRole("button", { name: "Ocultar contraseña" }));
  expect(field.type).toBe("password");
});
it("usa el dictamen del servidor aunque el porcentaje visual se redondee", () => {
  render(
    <Score
      result={{
        attemptId: 1,
        lessonId: 1,
        correct: 7999,
        total: 10000,
        passed: false,
      }}
    />,
  );
  expect(screen.getByText(/Refuerzo/)).toBeTruthy();
});
it("solicita primero el token y deja el formulario abierto tras un error", async () => {
  const login = vi.fn();
  const request = vi
    .fn()
    .mockResolvedValueOnce(
      Response.json({ token: "test-token", headerName: "X-CSRF-TOKEN" }),
    )
    .mockResolvedValueOnce(
      Response.json({ message: "Acceso rechazado" }, { status: 401 }),
    );
  vi.stubGlobal("fetch", request);
  render(<Login info="" onLogin={login} />);
  fireEvent.change(screen.getByLabelText("Usuario"), {
    target: { value: "alumno" },
  });
  fireEvent.change(screen.getByLabelText("Contraseña"), {
    target: { value: crypto.randomUUID() },
  });
  fireEvent.click(screen.getByRole("button", { name: "Entrar" }));
  await waitFor(() =>
    expect(screen.getByRole("alert").textContent).toContain("Acceso rechazado"),
  );
  expect(request.mock.calls[0][0]).toBe("/api/auth/csrf");
  expect(request.mock.calls[1][1].headers["X-CSRF-TOKEN"]).toBe("test-token");
  expect(login).not.toHaveBeenCalled();
});
it("avisa si faltan preguntas y no permite publicar un banco insuficiente", () => {
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  render(
    <Editor
      group={{ id: 1, name: "Prueba", lessons: [], students: [], reviews: [] }}
      done={vi.fn()}
      close={vi.fn()}
    />,
  );
  expect(screen.getByText(/Se repetirán preguntas/)).toBeTruthy();
  fireEvent.change(screen.getByLabelText("Preguntas por intento"), {
    target: { value: "5" },
  });
  expect(screen.getByRole("alert").textContent).toContain(
    "Agregá más preguntas",
  );
  expect(
    (
      screen.getByRole("button", {
        name: "Publicar sesión",
      }) as HTMLButtonElement
    ).disabled,
  ).toBe(true);
});
