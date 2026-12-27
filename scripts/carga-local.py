#!/usr/bin/env python3
"""Ráfagas sincronizadas de 30 alumnos. Solo levanta y consulta un JAR local desechable."""

from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from hashlib import sha256
from http.client import HTTPConnection
from http.cookies import SimpleCookie
import json
import math
import os
from pathlib import Path
import platform
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import threading
import time

N = 30
JAR = Path(__file__).resolve().parent.parent / "backend" / "target" / "yeff.jar"
HOST = "127.0.0.1"
MIB = 1024 * 1024


def available_memory():
    """Evitar lanzar la JVM en un equipo corto de memoria, incluso dentro de cgroup v2."""
    values = []
    try:
        values.append(int(re.search(r"MemAvailable:\s+(\d+)", Path("/proc/meminfo").read_text())[1]) * 1024)
    except (OSError, TypeError, ValueError):
        pass
    try:
        root = Path("/sys/fs/cgroup")
        values.append(int((root / "memory.max").read_text()) - int((root / "memory.current").read_text()))
    except (OSError, ValueError):
        pass
    return min(values) / MIB if values else None


def resources(pid):
    """Tiempo de CPU acumulado y máximo residente de la JVM en Linux."""
    try:
        root = Path("/proc") / str(pid)
        fields = (root / "stat").read_text().split(") ", 1)[1].split()
        cpu = (int(fields[11]) + int(fields[12])) / os.sysconf("SC_CLK_TCK")
        rss = int(re.search(r"VmHWM:\s+(\d+)", (root / "status").read_text())[1]) / 1024
        return cpu, rss
    except (OSError, AttributeError, IndexError, TypeError, ValueError):
        return None, None


@contextmanager
def local_server():
    if not JAR.is_file():
        raise RuntimeError("Primero compilá la aplicación con bash scripts/compilar.sh.")
    free = available_memory()
    if free is not None and free < 1024:
        raise RuntimeError("Hay menos de 1 GiB libre. No se inició la prueba.")
    with tempfile.TemporaryDirectory(prefix="yeff-prueba-") as directory:
        jar = Path(directory) / "yeff.jar"
        shutil.copyfile(JAR, jar)
        fingerprint = sha256(jar.read_bytes()).hexdigest()
        password = secrets.token_urlsafe(24)
        env = {k: os.environ[k] for k in ("PATH", "JAVA_HOME", "LANG", "SystemRoot") if k in os.environ}
        db = "jdbc:h2:mem:prueba_local;MODE=Oracle;DB_CLOSE_DELAY=-1"
        env.update(
            YEFF_ADMIN_PASSWORD=password, SERVER_ADDRESS=HOST, SERVER_PORT="0",
            SPRING_PROFILES_ACTIVE="prueba-local", SPRING_DATASOURCE_URL=db,
            SPRING_DATASOURCE_USERNAME="sa", SPRING_DATASOURCE_PASSWORD="",
            SPRING_FLYWAY_URL=db, SPRING_FLYWAY_USER="sa", SPRING_FLYWAY_PASSWORD="",
        )
        java = shutil.which("java")
        if not java:
            raise RuntimeError("Se necesita Java 21.")
        version = subprocess.check_output([java, "-version"], env=env, stderr=subprocess.STDOUT, text=True)
        # El puerto lo elige el sistema. No se admiten URLs ni procesos preexistentes.
        log = Path(directory) / "inicio.log"
        with log.open("wb") as out:
            process = subprocess.Popen(
                [java, "-Xms48m", "-Xmx448m", "-jar", jar.name],
                cwd=directory, env=env, stdout=out, stderr=subprocess.STDOUT,
            )
        try:
            deadline = time.monotonic() + 90
            while time.monotonic() < deadline:
                if process.poll() is not None:
                    raise RuntimeError("La JVM terminó durante el arranque.")
                output = log.read_text(errors="replace")
                match = re.search(r"Tomcat started on port (\d+)", output)
                if match and "Started YeffApplication" in output:
                    break
                time.sleep(0.2)
            else:
                raise RuntimeError("El servidor local no arrancó en 90 segundos.")
            port = int(match[1])
            metadata = {
                "jar_sha256": fingerprint, "java": version.splitlines()[0],
                "python": platform.python_version(), "so": platform.system(),
                "cpu_logicas_visibles": len(os.sched_getaffinity(0)) if hasattr(os, "sched_getaffinity") else os.cpu_count(),
                "heap_max_mib": 448,
            }
            yield process, port, password, metadata
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=12)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


class HttpFailure(Exception):
    def __init__(self, status):
        self.status = status
        super().__init__(f"HTTP {status}")


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


class Client:
    """Una sesión, un juego de cookies y una conexión por cuenta ficticia."""
    def __init__(self, port, username, password):
        self.http = HTTPConnection(HOST, port, timeout=30)
        self.cookies = {}
        self.credentials = {"username": username, "password": password}
        self.requests = 0
        self.failures = 0
        self.submitted = None
        self.error = None

    def call(self, path, payload=None):
        headers = {"Accept": "application/json"}
        body = None
        if payload is not None:
            token = self.call("auth/csrf")
            headers[token["headerName"]] = token["token"]
            headers["Content-Type"] = "application/json"
            body = json.dumps(payload).encode()
        if self.cookies:
            headers["Cookie"] = "; ".join(f"{key}={value}" for key, value in self.cookies.items())
        self.requests += 1
        try:
            # HTTPConnection no usa proxy del entorno ni sigue redirecciones.
            self.http.request("POST" if body is not None else "GET", "/api/" + path, body, headers)
            response = self.http.getresponse()
            data = response.read()
            for name, value in response.getheaders():
                if name.lower() == "set-cookie":
                    for key, item in SimpleCookie(value).items():
                        self.cookies[key] = item.value
            if response.status not in (200, 204):
                raise HttpFailure(response.status)
            return json.loads(data) if data else None
        except Exception:
            self.failures += 1
            raise

    def login(self, role):
        user = self.call("auth/login", self.credentials)
        check(user["role"] == role and user["username"] == self.credentials["username"], "Perfil incorrecto")

    def lessons(self):
        lesson, = self.call("student/lessons")
        check(lesson["status"] == "PRACTICE", "Estado de inicio incorrecto")
        self.lesson = lesson["id"]

    def start(self, mode):
        activity = self.call(f"student/lessons/{self.lesson}/start", {})
        check(activity["mode"] == mode and len(activity["questions"]) == 5, "Actividad inesperada")
        self.attempt = activity["attemptId"]
        self.questions = activity["questions"]
        check(len({q["id"] for q in self.questions}) == 5, "Preguntas repetidas")

    def answer(self, index, solutions):
        question = self.questions[index]
        correction = self.call(f"student/attempts/{self.attempt}/answer", {
            "questionId": question["id"], "answer": solutions[question["prompt"]],
        })
        check(correction["correct"] and correction["finished"] == (index == 4), "Corrección incorrecta")

    def submit(self, solutions):
        answers = [{"questionId": q["id"], "answer": solutions[q["prompt"]]} for q in self.questions]
        answers[0]["answer"] = "Incorrecta para el ensayo"
        grade = self.call(f"student/attempts/{self.attempt}/submit", {"answers": answers})
        check((grade["correct"], grade["total"], grade["passed"]) == (4, 5, True), "Nota distinta de 80 %")
        check(grade["attemptId"] == self.attempt, "Identificador de entrega incorrecto")
        self.submitted = self.attempt

    def verify(self):
        lesson, = self.call("student/lessons")
        check(lesson["status"] == "PASSED" and len(lesson["results"]) == 1, "Progreso incorrecto")


def prepare(teacher, students):
    # El profesor inicial se crea después de que Tomcat anuncie el puerto.
    for trial in range(5):
        try:
            teacher.login("TEACHER")
            break
        except HttpFailure as exc:
            if exc.status != 401 or trial == 4:
                raise
            time.sleep(1)
    teacher.call("teacher/groups", {"name": "Clase local de rendimiento"})
    group, = teacher.call("teacher/groups")
    path = "teacher/groups/" + str(group["id"])
    draft = teacher.call("teacher/template")
    teacher.call(path + "/lessons", draft)
    for i, student in enumerate(students, 1):
        teacher.call(path + "/students", {**student.credentials, "displayName": f"Prueba {i:02d}"})
    enrolled, = teacher.call("teacher/groups")
    check(len(enrolled["students"]) == N, "Matrícula incompleta")
    return {question["prompt"]: question["answers"][0] for question in draft["questions"]}


def validate_dashboard(teacher, students):
    group, = teacher.call("teacher/groups")
    expected = {s.credentials["username"]: s.submitted for s in students}
    verified = 0
    for entry in group["students"]:
        results = entry["results"]
        if len(results) == 1 and entry["passed"] == 1:
            result = results[0]
            if result["attemptId"] == expected.get(entry["username"]) and result["correct"] == 4 and result["total"] == 5:
                verified += 1
    return verified


def percentiles(samples):
    ordered = sorted(samples)
    def value(fraction):
        return round(1000 * ordered[math.ceil(fraction * len(ordered)) - 1], 1)
    return {"n": len(samples), "p50_ms": value(0.50), "p95_ms": value(0.95), "max_ms": value(1.0)}


def run(process, teacher, students, solutions):
    samples = defaultdict(list)
    timings = Counter()
    errors = Counter()
    phases = [
        ("login", lambda s: s.login("STUDENT")),
        ("listar", Client.lessons),
        ("abrir_practica", lambda s: s.start("PRACTICE")),
        *(("responder", lambda s, i=i: s.answer(i, solutions)) for i in range(5)),
        ("abrir_examen", lambda s: s.start("EXAM")),
        ("entregar", lambda s: s.submit(solutions)),
        ("verificar", Client.verify),
        ("salir", lambda s: s.call("auth/logout", {})),
    ]
    cpu_start, _ = resources(process.pid)
    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=N) as pool:
        for phase, action in phases:
            active = [s for s in students if not s.error]
            if not active:
                break
            check(process.poll() is None, "La JVM terminó durante la prueba")
            gate = threading.Barrier(len(active), timeout=20)

            def worker(student):
                gate.wait()
                moment = time.perf_counter()
                try:
                    action(student)
                except Exception as exc:
                    kind = str(exc) if isinstance(exc, (HttpFailure, RuntimeError)) else type(exc).__name__
                    student.error = phase + " · " + kind
                return time.perf_counter() - moment

            for student, elapsed in zip(active, pool.map(worker, active)):
                timings[phase] += 1
                if student.error:
                    errors[student.error] += 1
                else:
                    samples[phase].append(elapsed)

    elapsed = time.perf_counter() - start
    cpu_end, peak = resources(process.pid)
    verified = validate_dashboard(teacher, students)
    completed = sum(1 for s in students if not s.error)
    requests = sum(s.requests for s in students)
    failed_http = sum(s.failures for s in students)
    summary = {
        "alumnos": N, "recorridos_correctos": completed, "notas_validadas": verified,
        "acciones": sum(timings.values()), "errores_de_accion": dict(errors),
        "peticiones_http": requests, "errores_http": failed_http,
        "porcentaje_error_http": round(100 * failed_http / requests, 3) if requests else None,
        "duracion_s": round(elapsed, 3), "peticiones_por_s": round(requests / elapsed, 2),
        "cpu_jvm_s": round(cpu_end - cpu_start, 2) if None not in (cpu_end, cpu_start) else None,
        "rss_max_jvm_mib": round(peak, 1) if peak else None,
        "acciones_exitosas": {key: percentiles(values) for key, values in samples.items()},
    }
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    return completed == N and verified == N and not failed_http and len({s.submitted for s in students}) == N


def main():
    if len(sys.argv) != 1:
        raise RuntimeError("Este ensayo solo ejecuta el JAR local. No admite argumentos.")
    with local_server() as (process, port, password, metadata):
        print(json.dumps(metadata, ensure_ascii=False, indent=2), flush=True)
        teacher = Client(port, "profesor", password)
        students = [Client(port, f"prueba_{i:02d}", secrets.token_urlsafe(24)) for i in range(1, N + 1)]
        try:
            solutions = prepare(teacher, students)
            print("30 alumnos creados. Comienzan las rondas simultáneas.", flush=True)
            return 0 if run(process, teacher, students, solutions) else 1
        finally:
            for client in [teacher, *students]:
                client.http.close()


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, RuntimeError, HttpFailure) as failure:
        sys.exit(str(failure))
