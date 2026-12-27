# API · Referencia del profesor

Todas las rutas llevan el prefijo `/api`. Por ejemplo, para ver las clases usá `GET /api/teacher/groups`. Reemplazá las llaves de la ruta por identificadores. Los cuerpos usan JSON salvo los fragmentos de video. Un código 200 devuelve datos y un 204 deja el cuerpo vacío. Los ejemplos abreviados entre llaves enumeran campos.

## OpenAPI y Swagger

Con el servidor detenido, iniciá con `YEFF_API_DOCS=true bash scripts/iniciar.sh` y entrá como profesor. Desde ese navegador abrí [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) o [el esquema JSON](http://127.0.0.1:8080/v3/api-docs). La documentación está deshabilitada por defecto. Swagger permite ejecutar lecturas. El esquema se genera desde los controladores con [springdoc](https://springdoc.org/). Para los cuerpos de escritura y las reglas de negocio usá las tablas siguientes.

## Acceso y sesión

1. Consultá `GET /api/auth/csrf` y conservá la cookie de sesión.
2. Para cada `POST`, incluido el inicio de sesión, enviá el valor de `token` en la cabecera indicada por `headerName`. El cliente vuelve a solicitarlo antes de cada escritura.
3. Al ingresar cambia el identificador de sesión y se invalida el token anterior. La sesión vence tras 30 minutos de inactividad.

| Método y ruta | Cuerpo | Respuesta |
|---|---|---|
| `GET /health/ready` | — | Pública. 200 · `{"status":"UP"}` cuando el servicio y la base con el profesor activo están listos. 503 · `{"status":"DOWN"}` mientras no lo estén. No crea una sesión. |
| `GET /auth/csrf` | — | 200 · `{token, headerName}`. Disponible antes del acceso. |
| `POST /auth/login` | `{username, password, deviceName?}` | 200 · `{username, displayName, role}`. Si el navegador requiere aprobación, 428 para solicitar nombre o 202 con `{confirmation}` al quedar pendiente. |
| `GET /auth/me` | — | 200 · Perfil de la sesión actual. |
| `POST /auth/password` | `{currentPassword, newPassword}` | 204 · Cierra la sesión y revoca las demás al volver a consultar el servidor. |
| `POST /auth/logout` | — | 204 · Cierra la sesión actual. |

Los perfiles son `TEACHER` y `STUDENT`. Las nuevas contraseñas requieren de 12 a 128 caracteres. No hay registro público. Consultá [gestión de cuentas y navegadores](acceso.md) para ver las rutas de autorización, suspensión, restablecimiento y actividad.

## Profesor · Clase y panel

| Método y ruta | Cuerpo | Respuesta |
|---|---|---|
| `GET /teacher/groups` | — | 200 · Clases propias. |
| `GET /teacher/template` | — | 200 · Plantilla editable con respuestas. |
| `POST /teacher/groups` | `{name}` | 204 · Crea la clase con su primer bloque. |
| `POST /teacher/groups/{id}/students` | `{username, displayName, password}` | 204 · Crea la cuenta y la inscripción juntas. |
| `POST /teacher/groups/{id}/lessons` | Sesión completa | 204 · Publica directamente en el bloque activo. |
| `POST /teacher/reviews/{id}/resolve` | — | 204 · Atiende una solicitud voluntaria de repaso. |

Después de una escritura, volvé a consultar las clases. El nombre de clase y cada título admiten 100 caracteres. El nombre visible admite 80. El usuario admite de 3 a 40 letras sin tildes, números, puntos, guiones y guiones bajos.

Cada clase devuelve `{id, name, activeBlock, enforceExit, blocks, students, lessons, reviews}`.

| Lista | Campos de cada elemento |
|---|---|
| `blocks` | `{number, title, archived}`. Incluye bloques archivados. |
| `students` | `{id, username, displayName, passed, progress, results}`. Aquí `passed` cuenta sesiones aprobadas y `progress` es el porcentaje entero sobre 30. |
| `lessons` | `{id, title, position, questionCount, bankSize}`. Las cantidades corresponden a la práctica y a todo su banco. |
| `reviews` | `{id, displayName, topic, lessonId}`. Solicitudes pendientes de la clase. |
| `results` | `{lessonId, attemptId, correct, total, passed, version}`. Aquí `passed` es un booleano. Se omiten exámenes pendientes o anulados. |

## Profesor · Bloques y contenido

Las siguientes operaciones requieren una clase propia. Un bloque se identifica por su número dentro de esa clase. Solo se puede archivar un bloque inactivo. Al cambiar de bloque, el alumnado pierde acceso al anterior y conserva su historial.

| Método y ruta | Entrada y resultado |
|---|---|
| `POST /teacher/groups/{group}/blocks` | `{title}` crea el siguiente bloque. 204. |
| `POST /teacher/groups/{group}/blocks/{block}/rename` | `{title}` cambia el nombre. 204. |
| `POST /teacher/groups/{group}/blocks/{block}/activate` | Activa el bloque para esa clase. 204. |
| `POST /teacher/groups/{group}/blocks/{block}/archive` | Oculta el bloque. 204. |
| `POST /teacher/groups/{group}/blocks/{block}/restore` | Recupera el bloque sin activarlo. 204. |
| `GET /teacher/groups/{group}/blocks/{block}/lessons` | 200 · Catálogo de `{id, title, position, version, hasDraft, archived}`. |
| `POST /teacher/groups/{group}/blocks/{block}/drafts` | Sesión en preparación. 200 con `{id}`. |
| `POST /teacher/groups/{group}/blocks/{block}/import` | `{lessons, publish}` importa una lista de 1 a 30 sesiones. 204. Si una falla, se revierte todo el lote. |
| `GET /teacher/lessons/{id}/draft` | 200 · Borrador o última versión publicada para editar y previsualizar. |
| `POST /teacher/lessons/{id}/draft` | Reemplaza el borrador con la sesión enviada. 204. |
| `POST /teacher/lessons/{id}/publish` | Valida el borrador y crea otra publicación. 204. |
| `GET /teacher/lessons/{id}/versions` | 200 · Lista de `{version, title}` desde la más reciente. |
| `GET /teacher/lessons/{id}/versions/{version}` | 200 · Copia de esa publicación con preguntas y variantes. |
| `POST /teacher/lessons/{id}/move` | `{position}` reordena dentro del bloque. 204. |
| `POST /teacher/lessons/{id}/duplicate` | `{groupId, blockNo}` copia los contenidos editables como borrador sin video ni resultados. 200 con `{id}`. |
| `POST /teacher/lessons/{id}/archive` | Oculta la sesión. 204. |
| `POST /teacher/lessons/{id}/restore` | Restaura la sesión. 204. |

Cada borrador o sesión archivada sigue ocupando una de las 30 posiciones. La versión 0 indica que aún no se publicó. Guardar otro borrador deja intacta la versión publicada.

### Ejemplo de sesión con dos bancos

```json
{
  "title": "Saludos",
  "instructions": "Leé cada situación antes de responder.",
  "minutes": {"video": 10, "guided": 20, "intensive": 35, "integration": 10, "exam": 15},
  "questionsPerAttempt": 1,
  "practiceSections": [{"name": "Práctica guiada", "count": 1}],
  "questions": [
    {
      "prompt": "Elegí un saludo informal en inglés.",
      "topic": "Saludos",
      "section": "Práctica guiada",
      "type": "CHOICE",
      "options": ["Hi", "Bye"],
      "answers": ["Hi"],
      "explanation": "Hi sirve para saludar.",
      "commonErrors": [{"answer": "Bye", "explanation": "Bye sirve para despedirse."}],
      "difficulty": 1
    }
  ],
  "examQuestionsPerAttempt": 1,
  "examQuestions": [
    {
      "prompt": "Escribí un saludo en inglés.",
      "topic": "Saludos",
      "type": "OPEN",
      "skill": "Producción escrita",
      "objective": "Usar un saludo informal",
      "errorType": "Registro incorrecto",
      "reinforcementSection": "Práctica guiada",
      "answers": ["Hello", "Hi"],
      "explanation": "Podés usar Hello o Hi para saludar.",
      "punctuationSensitive": false
    }
  ]
}
```

- **Duración.** Las instrucciones admiten hasta 1000 caracteres. Los cinco tiempos son orientativos y toman los valores del ejemplo al omitir `minutes`. Cada tiempo admite de 0 a 180 minutos y la suma debe ser positiva.
- **Bancos.** Para publicar, cada banco utilizado requiere de 1 a 200 consignas distintas. La cantidad por intento no puede superar su tamaño ni 50 preguntas. Si se omite la cantidad de práctica se usa el tamaño de su banco con ese tope. Un examen con banco separado aplica la misma regla. Un examen compartido usa por defecto la cantidad de práctica. Si omitís `examQuestions`, el examen comparte el banco de práctica. Los temas del examen separado deben existir con el mismo nombre en la práctica.
- **Apartados.** En `practiceSections` podés fijar el orden y la cuota de cada apartado. Los nombres deben ser únicos y coincidir con los valores de `section` de todas las preguntas de práctica. Cada cuota es positiva y debe tener suficientes preguntas. La suma debe coincidir con `questionsPerAttempt`. Al omitir la lista se conserva una práctica única.
- **Preguntas.** Cada una tiene tema de hasta 80 caracteres, consigna y explicación de hasta 500, y de 1 a 12 respuestas válidas de hasta 250 caracteres. La primera es la referencia. El apartado admite 100 caracteres, la dificultad va del 1 al 3 y se admiten hasta 12 errores frecuentes.
- **Etiquetas docentes.** `skill`, `objective`, `errorType` y `reinforcementSection` son opcionales. Cada campo admite hasta 100 caracteres, se conserva en su versión y queda fuera de las consignas entregadas al alumno. Si indicás un apartado de refuerzo, debe contener al menos una pregunta de práctica con el mismo tema.
- **Corrección.** Por defecto se ignoran diferencias de mayúsculas y espacios y se conserva la puntuación. Configurá `caseSensitive`, `spaceSensitive` y `punctuationSensitive` por pregunta. Los tipos `CHOICE` y `TRUE_FALSE` requieren opciones con al menos una respuesta válida. En `OPEN`, una respuesta de examen desconocida queda pendiente. Los ejercicios de texto y de orden se comparan con variantes predefinidas.

## Alumno

El servidor identifica al alumno por la sesión y verifica su inscripción. En las rutas de intentos, `{id}` es el `attemptId` recibido al iniciar la actividad.

| Método y ruta | Entrada y respuesta |
|---|---|
| `GET /student/blocks` | 200 · Lista de `{groupId, groupName, number, title, active}` sin archivados. |
| `GET /student/lessons` | 200 · Sesiones visibles con los campos de `lessons` más `groupId`, `groupName`, `blockNo`, `version`, `status`, `results`, `minutes`, `instructions` y `enforceExit`. |
| `POST /student/lessons/{id}/start` | 200 · `{attemptId, mode, questions, enforceExit}`. Cada pregunta incluye `{id, prompt, type, options, section}`. |
| `POST /student/attempts/{id}/answer` | `{"questionId":12,"answer":"Hi"}` devuelve 200 con `{correct, expected, explanation, finished}` en práctica o refuerzo. |
| `POST /student/attempts/{id}/submit` | `{"answers":[{"questionId":13,"answer":"Hello"}]}` devuelve 200 con `{lessonId, attemptId, correct, total, passed, pending, feedback}`. Cada corrección incluye `{questionId, correct, expected, explanation, pending}`. |
| `GET /student/attempts/{id}/feedback` | 200 · Correcciones del examen calificado del propio alumno en el bloque activo. Solo se indica una variante esperada para los errores. 404 si sigue abierto, anulado, pendiente o inaccesible. |
| `POST /student/attempts/{id}/questions/{questionId}/review` | 204 · Pide repaso incluso tras aprobar. Una solicitud pendiente por alumno, clase y tema. |
| `POST /student/attempts/{id}/study` | 204 · Registra un pulso de actividad. Cada intervalo aporta hasta 25 segundos. |
| `POST /student/attempts/{id}/exit` | `{reason}` de hasta 100 caracteres. 204 · Anula solo el intento abierto si la regla del grupo está activa. |

Al listar las sesiones y al iniciar una actividad también se devuelven `sectionName`, `sectionIndex` y `sectionCount`. Los apartados se numeran desde 1. En la lista del alumno, `questionCount` indica el tamaño del apartado actual durante la práctica y el tamaño previsto del examen en los demás estados. Los ejercicios efectivos de un refuerzo dependen de los errores.

### Reglas de avance

1. Si hay un video publicado, el servidor exige la marca de visualización antes de iniciar. El alumno mantiene la versión del último intento válido. Un intento abierto conserva su identificador y selección.
2. `PRACTICE` y `REINFORCEMENT` se completan al responder todas las preguntas. Se ofrece retroalimentación inmediata. Al completar un apartado, `finished` vale verdadero para ese intento. La sesión sigue en `PRACTICE` hasta terminar el último apartado. La selección evita duplicados internos y prioriza preguntas nuevas. Un banco pequeño puede repetir preguntas entre actividades.
3. `EXAM` exige todas las respuestas en una entrega. Si aparece `pending: true`, el estado es `REVIEW_PENDING` y la calificación todavía es provisional. El docente debe resolver todas las respuestas abiertas pendientes.
4. Desde el 80 % exacto se pasa a `PASSED`. Una nota inferior exige refuerzo de los temas fallados. El servidor selecciona primero ejercicios del apartado y tema indicados para cada error. Cuando el docente omite el apartado de refuerzo, se usa el tema. Se asigna un ejercicio de práctica por error hasta agotar las preguntas disponibles sin duplicados. En la siguiente evaluación se evitan las preguntas del examen previo cuando es posible.
5. Reenviar las mismas respuestas conserva el resultado. Cambiarlas tras la entrega produce 409. Una salida registrada obliga a empezar de nuevo el apartado o examen activo y conserva los apartados terminados. Las preguntas anuladas cuentan como vistas para variar la nueva selección. Si el navegador no informa la salida, el servidor puede conservar el intento abierto.

## Profesor · Correcciones e incidentes

| Método y ruta | Entrada y resultado |
|---|---|
| `GET /teacher/groups/{group}/pending` | 200 · Lista de `{attemptId, questionId, displayName, title, prompt, answer, expected}`. |
| `POST /teacher/attempts/{id}/questions/{question}/decide` | `{accept, addVariant?}`. 204 · Actualiza el resultado. Para guardar la respuesta como variante se requiere aceptación, versión vigente y ningún borrador pendiente. Se genera otra versión. |
| `POST /teacher/groups/{group}/policy` | `{enforceExit}` cambia la regla de salidas. 204. |
| `GET /teacher/groups/{group}/incidents` | 200 · Lista de `{attemptId, displayName, title, reason, occurredAt, reviewed}`. |
| `POST /teacher/incidents/{id}/resolve` | 204 · Marca la incidencia del intento como revisada y conserva el registro. |

## Video e informes

El video se asocia a la sesión y tiene su propio ciclo de publicación. Un reemplazo del video activo afecta las versiones de esa misma sesión. La marca de visualización es una confirmación del cliente y no demuestra atención continua.

| Método y ruta | Entrada y resultado |
|---|---|
| `GET /teacher/lessons/{lesson}/video` | Clips de la sesión, incluido el que está en preparación. |
| `POST /teacher/lessons/{lesson}/video/init` | `{name, size, fingerprint}` inicia o reanuda una carga MP4. Devuelve `{id, provider, offset, headers}`. |
| `POST /teacher/lessons/{lesson}/video/{id}/part?offset=0` | Solo carga local. Enviá hasta 4 MiB en `application/octet-stream` y usá el siguiente `offset` devuelto. |
| `POST /teacher/lessons/{lesson}/video/{id}/sync` | Consulta el estado de preparación. |
| `POST /teacher/lessons/{lesson}/video/{id}/publish` | Publica un clip listo. 204. |
| `GET /student/lessons/{lesson}/video` | Clips publicados para el alumno. |
| `POST /student/lessons/{lesson}/video/{id}/watched` | Registra la visualización. 204. |
| `GET /teacher/lessons/{lesson}/video/{id}/file` y `GET /student/lessons/{lesson}/video/{id}/file` | Reproducción local del MP4 con permisos por perfil. |
| `GET /teacher/groups/{group}/blocks/{block}/report` | Devuelve `{plan, students, exams, topics, written}`. |
| `POST /teacher/groups/{group}/blocks/{block}/report/plan` | `{errorWeight, requestWeight, text}` guarda el plan. Cada peso va de 0 a 100 y al menos uno debe ser positivo. 204. |
| `POST /teacher/groups/{group}/blocks/{block}/report/written` | `{studentId, title, grade}` registra un examen presencial. Nota de 0 a 100 con hasta dos decimales. 204. |

## Errores habituales

Los errores controlados tienen la forma `{"message":"Actividad no encontrada."}`.

| Código | Significado |
|---|---|
| 400 | Campos inválidos o desconocidos, banco insuficiente, respuestas incompletas o repetidas. |
| 401 | Credenciales incorrectas o sesión de acceso ausente. |
| 403 | Perfil sin permiso o token CSRF inválido. |
| 404 | Recurso inexistente o fuera de la clase o cuenta autorizada. |
| 409 | Duplicado, bloque lleno, actividad incompatible, video pendiente, respuesta fijada o versión modificada. |
| 413 | Fragmento de video demasiado grande. |
| 428 | Falta nombrar el navegador bajo control de acceso. |
| 429 | Se alcanzó el límite de intentos de acceso o de solicitudes de autorización. |
