# API · Primer recorrido funcional

Las rutas usan el prefijo `/api`. Las tablas muestran lo que se agrega después. Los identificadores entre llaves se reemplazan por números. Los cuerpos se envían como JSON. Una respuesta 200 incluye datos y una 204 queda vacía.

## Acceso y sesión

1. Consultá `GET /api/auth/csrf` y conservá la cookie de sesión.
2. Para cada `POST`, incluido el inicio de sesión, enviá el valor de `token` en la cabecera indicada por `headerName`. El cliente solicita el token antes de cada operación.
3. Al iniciar sesión cambia el identificador de sesión y se invalida el token anterior. El navegador conserva la cookie de acceso, configurada con `HttpOnly` y `SameSite=Strict`. La sesión vence tras 30 minutos de inactividad.

| Método y ruta | Cuerpo | Respuesta |
|---|---|---|
| `GET /auth/csrf` | — | 200 · `{token, headerName}`. Disponible antes del acceso. |
| `POST /auth/login` | `{username, password}` | 200 · `{username, displayName, role}`. El rol es `TEACHER` o `STUDENT`. |
| `GET /auth/me` | — | 200 · Perfil de la sesión actual. |
| `POST /auth/password` | `{currentPassword, newPassword}` | 204 · Cierra la sesión y revoca las demás al volver a consultar el servidor. |
| `POST /auth/logout` | — | 204 · Cierra la sesión actual. |

No hay registro público. Las nuevas contraseñas requieren entre 12 y 128 caracteres. El cambio requiere una contraseña diferente de la anterior.

## Profesor

| Método y ruta | Cuerpo | Respuesta |
|---|---|---|
| `GET /teacher/groups` | — | 200 · Lista de clases propias con alumnos, resultados, sesiones y repasos pendientes. |
| `GET /teacher/template` | — | 200 · Plantilla editable con el formato de publicación. Incluye respuestas. |
| `POST /teacher/groups` | `{name}` | 204 · Crea la clase y su primer bloque. |
| `POST /teacher/groups/{id}/students` | `{username, displayName, password}` | 204 · Crea la cuenta y la inscripción en la misma operación. |
| `POST /teacher/groups/{id}/lessons` | Publicación del ejemplo siguiente | 204 · Publica en la próxima posición libre, hasta 30 sesiones. |
| `POST /teacher/reviews/{id}/resolve` | — | 204 · Marca la solicitud como atendida. |

Después de una escritura, consultá las clases para obtener los identificadores y datos actualizados. El nombre de clase y el título admiten hasta 100 caracteres. El nombre visible admite 80. El usuario admite de 3 a 40 letras sin tildes, números, puntos, guiones y guiones bajos.

### Ejemplo de publicación

```json
{
  "title": "Saludos",
  "questionsPerAttempt": 1,
  "questions": [
    {
      "prompt": "Escribí un saludo informal en inglés.",
      "topic": "Saludos",
      "answers": ["Hi", "Hello"],
      "explanation": "Hi y Hello sirven para saludar.",
      "difficulty": 1
    },
    {
      "prompt": "Completá el saludo de la mañana. Good ___.",
      "topic": "Saludos",
      "answers": ["morning"],
      "explanation": "Usá Good morning antes del mediodía.",
      "difficulty": 1
    }
  ]
}
```

Se admiten de 1 a 50 consignas distintas por sesión. Cada una incluye tema (hasta 80 caracteres), consigna y explicación (hasta 500 cada una), y de 1 a 12 respuestas válidas (hasta 250 cada una). La dificultad opcional va de 1 a 3 y comienza en 1. Si omitís `questionsPerAttempt`, cada práctica y examen usa todo el banco. La cantidad debe ser positiva y no superar las preguntas disponibles.

### Estructura del panel

Cada clase devuelve `{id, name, students, lessons, reviews}`.

| Lista | Campos de cada elemento |
|---|---|
| `students` | `{id, username, displayName, passed, progress, results}`. Aquí `passed` cuenta sesiones aprobadas y `progress` es el porcentaje entero sobre 30. |
| `lessons` | `{id, title, position, questionCount, bankSize}`. Las dos cantidades indican preguntas por intento y preguntas totales del banco. |
| `reviews` | `{id, displayName, topic, lessonId}`. Solo solicitudes pendientes. |
| `results` | `{lessonId, attemptId, correct, total, passed}`. Aquí `passed` es un booleano. La última fila del alumno corresponde a la entrega más reciente. |

## Alumno

El servidor deduce el alumno de la sesión y comprueba su inscripción. En las rutas de intentos, `{id}` es el `attemptId` recibido al iniciar la actividad.

| Método y ruta | Cuerpo | Respuesta |
|---|---|---|
| `GET /student/lessons` | — | 200 · Sesiones visibles con los campos de `lessons` más `groupName`, `status` y `results` propios de cada sesión. |
| `POST /student/lessons/{id}/start` | — | 200 · `{attemptId, mode, questions}`. Cada pregunta incluye solo `{id, prompt}`. |
| `POST /student/attempts/{id}/answer` | `{"questionId":12,"answer":"Hi"}` | 200 · `{correct, expected, explanation, finished}` para práctica o refuerzo. |
| `POST /student/attempts/{id}/submit` | `{"answers":[{"questionId":13,"answer":"morning"}]}` | 200 · Resultado del examen más `feedback`, lista de `{questionId, correct, expected, explanation}`. |
| `POST /student/attempts/{id}/questions/{questionId}/review` | — | 204 · Pide repaso del tema, incluso tras aprobar. Una solicitud pendiente por alumno, clase y tema. |

### Reglas de avance

- `PRACTICE` y `REINFORCEMENT` se completan al responder todas las preguntas. Volver a iniciar un intento abierto devuelve el mismo identificador y las preguntas pendientes.
- `EXAM` exige todas las respuestas en una sola entrega. Cada pregunta pesa lo mismo. Desde el 80 % exacto se pasa a `PASSED`. Una nota inferior exige un ejercicio de refuerzo del mismo tema por cada error antes de otro examen.
- Reenviar la misma entrega conserva el resultado. Cambiar una respuesta ya registrada produce 409. Pedir repaso conserva el avance y la nota.
- La comparación normaliza espacios y mayúsculas. Conserva tildes y puntuación. Solo acepta variantes configuradas. El banco es compartido por práctica y examen. La selección evita duplicados internos y prioriza preguntas nuevas. Un banco pequeño puede repetir preguntas entre actividades. Aún faltan bancos independientes y revisión docente de respuestas abiertas.

## Errores habituales

El cuerpo de los errores controlados tiene la forma `{"message":"Actividad no encontrada."}`.

| Código | Significado |
|---|---|
| 400 | Campos inválidos o desconocidos, banco insuficiente, respuestas incompletas o repetidas. |
| 401 | Credenciales incorrectas o sesión de acceso ausente. |
| 403 | Perfil sin permiso o token CSRF inválido. |
| 404 | Recurso inexistente o fuera de la clase o cuenta autorizada. |
| 409 | Usuario o clase duplicados, bloque lleno, actividad incompatible, respuesta ya fijada o sesión educativa aprobada. |
| 429 | Se agotaron los ocho intentos de acceso o cambio de contraseña por usuario e IP en una ventana de cinco minutos. El éxito reinicia el contador local. |
