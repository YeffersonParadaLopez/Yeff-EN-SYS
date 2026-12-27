#!/usr/bin/env bash
# Prueba efímera en una red interna de Docker. Ningún puerto se publica en el anfitrión.
set -euo pipefail
cd "$(dirname "$0")/.."
command -v docker >/dev/null || { echo "Se necesita Docker." >&2; exit 1; }
docker info >/dev/null
run_id="yeff-ci-$(openssl rand -hex 8)"
database="$run_id-db"
application="$run_id-web"
client="$run_id-client"
image="$run_id:local"
oracle_image="gvenzl/oracle-free:23-slim-faststart"
client_image="python:3.13-alpine"

credentials=$(mktemp -d)
cleanup() {
  rm -rf -- "$credentials"
  docker container rm --force --volumes "$client" "$application" "$database" >/dev/null 2>&1 || true
  docker network rm "$run_id" >/dev/null 2>&1 || true
  docker image rm "$image" >/dev/null 2>&1 || true
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# Solo la descarga de imágenes y la compilación necesitan acceso a los registros públicos.
docker build --file Dockerfile --tag "$image" .
docker pull "$oracle_image"
docker pull "$client_image"
docker network create --internal "$run_id" >/dev/null

# Sin archivos de claves ni secretos del repositorio. Se descartan al salir.
ORACLE_PASSWORD="Aa9$(openssl rand -hex 12)"
APP_USER_PASSWORD="Db7$(openssl rand -hex 12)"
YEFF_ADMIN_PASSWORD="$(openssl rand -hex 24)"
export ORACLE_PASSWORD APP_USER_PASSWORD YEFF_ADMIN_PASSWORD
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
  printf '::add-mask::%s\n' "$ORACLE_PASSWORD" "$APP_USER_PASSWORD" "$YEFF_ADMIN_PASSWORD"
fi
docker run --detach --name "$database" --network "$run_id" --shm-size=1g \
  --env ORACLE_PASSWORD --env APP_USER=YEFF_CI --env APP_USER_PASSWORD \
  "$oracle_image" >/dev/null

# Verificar el usuario real del esquema, además del estado general de la instancia.
sql() {
  docker exec -i "$database" bash -c '
    { printf "whenever sqlerror exit failure\nwhenever oserror exit failure\n"
      printf "connect %s/%s@//127.0.0.1:1521/FREEPDB1\n" "$APP_USER" "$APP_USER_PASSWORD"
      printf "set heading off feedback off echo off verify off\n"
      cat
      printf "\nexit success\n"
    } | sqlplus -s -L /nolog'
}
ready=false
for ((n=0; n<75; n++)); do
  if docker exec "$database" healthcheck.sh >/dev/null 2>&1 &&
     sql <<<"SELECT 'YEFF_READY' FROM dual;" 2>/dev/null | grep -q YEFF_READY; then
    ready=true
    break
  fi
  sleep 4
done
if [[ "$ready" != true ]]; then
  echo 'Oracle Free no habilitó el esquema de prueba en cinco minutos.' >&2
  exit 1
fi

# Los tres contenedores comparten localhost dentro del espacio de red de la base.
# El servidor lee los mismos archivos privados que en el despliegue.
(
  umask 077
  printf '%s' "$APP_USER_PASSWORD" > "$credentials/YEFF_DB_PASSWORD"
  printf '%s' "$YEFF_ADMIN_PASSWORD" > "$credentials/YEFF_ADMIN_PASSWORD"
  printf '%s' 'YEFF_CI' > "$credentials/YEFF_DB_USERNAME"
  printf '%s' 'jdbc:oracle:thin:@//127.0.0.1:1521/FREEPDB1' > "$credentials/YEFF_DB_URL"
)
docker run --detach --name "$application" --network "container:$database" \
  --env SERVER_ADDRESS=127.0.0.1 --env SERVER_PORT=8080 \
  --env SPRING_PROFILES_ACTIVE=oracle --env SPRING_CONFIG_IMPORT=configtree:/run/yeff/ \
  --user "$(id -u):$(id -g)" --volume "$credentials:/run/yeff:ro" \
  "$image" >/dev/null

# La prueba HTTP usa una sesión de profesor y otra de alumno con cookies y CSRF independientes.
if ! docker run --rm --interactive --name "$client" --network "container:$database" \
     --env YEFF_ADMIN_PASSWORD "$client_image" python3 - <<'PY'
import http.cookiejar
import json
import os
import secrets
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8080/api/"


def session():
    opener = urllib.request.build_opener(
        urllib.request.ProxyHandler({}),
        urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()),
    )

    def call(path, body=None, expected=None):
        request = urllib.request.Request(BASE + path)
        if body is not None:
            token = call("auth/csrf")
            request.add_header(token["headerName"], token["token"])
            request.add_header("Content-Type", "application/json")
            request.data = json.dumps(body).encode("utf-8")
        try:
            with opener.open(request, timeout=15) as response:
                return None if response.status == 204 else json.load(response)
        except urllib.error.HTTPError as exc:
            if expected is not None and exc.code == expected:
                return None
            raise RuntimeError(f"{path} devolvió HTTP {exc.code}") from None

    return call


teacher = session()
student = session()
for _ in range(90):
    try:
        with urllib.request.urlopen(BASE[:-4], timeout=4) as page:
            if b'id="root"' in page.read():
                break
    except (urllib.error.URLError, TimeoutError):
        pass
    time.sleep(2)
else:
    raise RuntimeError("No se pudo abrir la aplicación compilada en Docker.")

# El profesor inicial se crea tras arrancar el servidor HTTP.
for _ in range(5):
    profile = teacher("auth/login", {"username": "profesor", "password": os.environ["YEFF_ADMIN_PASSWORD"]}, 401)
    if profile:
        break
    time.sleep(2)
assert profile and profile["role"] == "TEACHER"
assert teacher("auth/me") == profile
assert teacher("health/ready") == {"status": "UP"}
teacher("teacher/groups", {"name": "Clase de integración"})
group, = teacher("teacher/groups")
path = f'teacher/groups/{group["id"]}'
account = {"username": "alumno_ci", "password": secrets.token_urlsafe(24)}
teacher(path + "/students", {**account, "displayName": "Estudiante de prueba"})
roster, = teacher(path + "/access")
assert roster["username"] == account["username"] and roster["enabled"]
draft = teacher("teacher/template")
for question in draft["questions"]:
    question.update(section="Práctica", skill="Escritura", objective="Responder", errorType="Forma", reinforcementSection="Práctica")
draft["practiceSections"] = [{"name": "Práctica", "count": draft["questionsPerAttempt"]}]
teacher(path + "/lessons", draft)
solutions = {q["prompt"]: q["answers"][0] for q in draft["questions"]}
assert student("auth/login", account)["role"] == "STUDENT"
assert student("teacher/template", expected=403) is None
lesson, = student("student/lessons")
start = f'student/lessons/{lesson["id"]}/start'
practice = student(start, {})
assert practice["mode"] == "PRACTICE" and practice["questions"]
for question in practice["questions"]:
    feedback = student(f'student/attempts/{practice["attemptId"]}/answer', {
        "questionId": question["id"], "answer": solutions[question["prompt"]]
    })
    assert feedback["correct"]
assert feedback["finished"]
exam = student(start, {})
assert exam["mode"] == "EXAM" and len(exam["questions"]) == 5
assert all("answers" not in question for question in exam["questions"])
answers = [{"questionId": q["id"], "answer": solutions[q["prompt"]]} for q in exam["questions"]]
answers[0]["answer"] = "Respuesta incorrecta para el ensayo"
submit = f'student/attempts/{exam["attemptId"]}/submit'
grade = student(submit, {"answers": answers})
assert grade["passed"] and (grade["correct"], grade["total"]) == (4, 5)
assert student(submit, {"answers": answers}) == grade
feedback = student(f'student/attempts/{exam["attemptId"]}/feedback')
assert len(feedback) == 5 and not feedback[0]["correct"] and feedback[0]["expected"]
report_path = path + "/blocks/1/report"
teacher(report_path + "/plan", {"text": "Prueba en Oracle", "errorWeight": 40, "requestWeight": 60})
report = teacher(report_path)
assert report["plan"]["text"] == "Prueba en Oracle" and report["exams"][0]["correct"] == 4
assert sum(t["errors"] for t in report["topics"]) == 1
record, = teacher("teacher/groups")[0]["students"]
assert record["passed"] == 1 and len(record["results"]) == 1
assert record["results"][0]["attemptId"] == grade["attemptId"]
student("auth/logout", {})
assert student("auth/me", expected=401) is None
print("Recorrido HTTP correcto. Una matrícula y una evaluación aprobada al 80 %.")
PY
then
  docker logs --tail 100 "$application" 2>&1 | grep -E 'ORA-[[:digit:]]+|Migration .* failed|SQL State|Error Code|Location|Line ' >&2 || true
  exit 1
fi

# Una consulta independiente comprueba que los resultados proceden de Oracle.
result="$(sql <<'SQL'
SELECT 'YEFF_ORACLE_OK' FROM dual
 WHERE (SELECT COUNT(*) FROM user_tables
         WHERE table_name IN ('APP_USER','ENROLLMENT','ACCESS_EVENT','LESSON_RELEASE','LESSON_VIDEO','REVIEW_PLAN')) = 6
   AND (SELECT COUNT(*) FROM enrollment) = 1
   AND (SELECT COUNT(*) FROM learning_attempt WHERE activity = 'EXAM' AND finished_at IS NOT NULL) = 1
   AND (SELECT SUM(i.is_correct) FROM learning_attempt a JOIN attempt_item i ON i.attempt_id = a.id
         WHERE a.activity = 'EXAM') = 4;
SQL
)"
[[ "$result" == *YEFF_ORACLE_OK* ]] || { echo 'Los datos persistidos en Oracle no coinciden.' >&2; exit 1; }
echo 'Oracle Free verificó las migraciones, la inscripción y la única nota almacenada.'
