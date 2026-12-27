# Datos · De la inscripción a la nota

Una **sesión educativa** es una lección publicada. Un **intento** es el trabajo de un alumno en una práctica, una evaluación o un refuerzo de esa lección. La **sesión de acceso** del navegador vence por inactividad y es independiente del historial académico.

## Modelo entidad-relación

Cada línea conecta dos tablas. Las dos barras indican una fila, el círculo permite cero y la pata de cuervo indica varias filas. El diagrama representa las relaciones del primer recorrido.

```mermaid
erDiagram
    app_user ||--o{ academy_group : dirige
    app_user ||--o{ enrollment : estudia
    academy_group ||--o{ enrollment : registra
    academy_group ||--|{ class_block : organiza
    class_block ||--o{ lesson : contiene
    lesson ||--|{ bank_question : ofrece
    bank_question ||--|{ accepted_answer : acepta
    app_user ||--o{ learning_attempt : realiza
    lesson ||--o{ learning_attempt : recibe
    learning_attempt ||--|{ attempt_item : selecciona
    bank_question ||--o{ attempt_item : aparece
    attempt_item ||--o{ review_request : origina
```

## Diccionario breve

Las claves primarias identifican las filas. Los campos terminados en `_id` enlazan con las tablas del diagrama. Los identificadores usan `NUMBER(19)`, los textos `VARCHAR2` y las fechas `TIMESTAMP WITH TIME ZONE`.

| Tabla | Clave primaria | Contenido y restricciones |
|---|---|---|
| `app_user` | `id` | `username` único en minúsculas, `display_name`, `password_hash`, `role` (TEACHER o STUDENT), `enabled` (0 o 1) y `credential_version` para revocar sesiones. |
| `academy_group` | `id` | `teacher_id`, `group_name` único para ese profesor y `active_block`, inicialmente 1. |
| `class_block` | `group_id, block_no` | `title` y número positivo dentro de la clase. |
| `enrollment` | `group_id, student_id` | Una inscripción por pareja de clase y alumno. |
| `lesson` | `id` | `group_id, block_no` identifican el bloque. `lesson_no` es único del 1 al 30 dentro del bloque. `title` y `batch_size` definen el título y la cantidad por práctica o examen. |
| `bank_question` | `id` | `lesson_id`, consigna `prompt`, tema `topic`, `explanation` y `difficulty` del 1 al 3. |
| `accepted_answer` | `question_id, variant_no` | `answer_text` guarda una variante por fila. La variante 1 es la respuesta que se muestra en la corrección. |
| `learning_attempt` | `id` | `student_id`, `lesson_id`, `activity`, `started_at` y `finished_at`. Sin fecha de cierre, el intento sigue abierto. |
| `attempt_item` | `attempt_id, question_id` | `item_no` fija el orden. `response_text` e `is_correct` (0 o 1) se guardan juntos. Ambos están vacíos antes de responder. |
| `review_request` | `id` | `attempt_id, question_id` apuntan al ejercicio concreto. `requested_at` registra la solicitud y `resolved_at` queda vacío hasta que el docente la atiende. |

## Cómo se conserva el historial

- **Normalización.** Cada respuesta aceptada ocupa una fila. Las tablas de inscripción y de ejercicios por intento resuelven las relaciones de muchos a muchos. En cada una, los datos propios de la relación dependen de la clave completa. El tema y la explicación se leen desde la pregunta, sin copiarlos a cada solicitud de repaso.
- **Notas y progreso.** El servidor cuenta los aciertos de cada examen cerrado. Aprueba cuando `aciertos × 100 ≥ preguntas × 80`. El panel ordena los resultados por fecha de entrega y desempata por identificador. El progreso cuenta sesiones distintas aprobadas sobre 30. Aprobar una sola con 4 de 5 aciertos da 80 % en el examen y 3 % de progreso redondeado.
- **Concurrencia.** Una transacción bloquea la fila del alumno al iniciar o entregar un intento y al pedir repaso. Dos pestañas recuperan la misma selección. El bloqueo de la clase ordena las publicaciones. Las claves compuestas impiden repetir una pregunta o una posición en un intento.
- **Límites.** El servidor comprueba los perfiles, la inscripción, el bloque activo y las solicitudes pendientes. La base por sí sola no impone todas esas reglas. La aplicación crea el bloque 1 y mantiene las publicaciones inmutables. Antes de habilitar edición histórica harán falta versiones de contenido.

## Migraciones

Flyway aplica [V1 de identidad](../backend/src/main/resources/db/migration/V1__identity.sql) y [V2 académica](../backend/src/main/resources/db/migration/V2__academic.sql). Las cuentas usan una columna de identidad y las entidades académicas comparten la secuencia `academic_id`. Los cambios futuros se agregan en otra migración.

El perfil local guarda H2 en `./data/yeff` relativo al directorio de ejecución. Las pruebas usan H2 en memoria en modo Oracle. Falta validar las migraciones y los bloqueos en una instancia real de Oracle.
