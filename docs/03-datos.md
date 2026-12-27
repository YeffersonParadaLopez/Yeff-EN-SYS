# Datos · De la inscripción a la nota

Una **sesión educativa** ocupa una posición del bloque. Una **versión** reúne el material publicado en un momento concreto. Un **intento** representa el trabajo de un alumno en una práctica, un examen o un refuerzo de esa versión. Cerrar la sesión de acceso del navegador conserva todo ese historial.

## Modelo entidad-relación y diccionario

Los tres diagramas muestran las relaciones principales. Las dos barras indican una fila, el círculo permite cero y la pata de cuervo indica varias filas. Las claves primarias identifican las filas. Los identificadores numéricos usan `NUMBER(19)`, los textos breves `VARCHAR2`, los textos extensos `CLOB` y las fechas `TIMESTAMP WITH TIME ZONE`.

### Identidad y grupos

```mermaid
erDiagram
    app_user ||--o{ browser_access : solicita
    app_user ||--o{ access_event : registra
    app_user ||--o{ academy_group : dirige
    app_user ||--o{ enrollment : estudia
    academy_group ||--o{ enrollment : registra
    academy_group ||--|{ class_block : organiza
    class_block ||--o| review_plan : prepara
    class_block ||--o{ written_exam : incluye
    enrollment ||--o{ written_exam : recibe
```

| Tabla | Clave primaria | Qué registra |
|---|---|---|
| `app_user` | `id` | Usuario único en minúsculas, nombre visible, resumen de contraseña, rol, habilitación, versión de credenciales y control de navegador. |
| `browser_access` | `id` | Solicitud, nombre del navegador, código, resumen del token y vencimiento. `approved_for` único permite una aprobación por alumno. |
| `access_event` | `id` | Cuenta afectada, actor cuando se conoce, operación y fecha. |
| `academy_group` | `id` | `teacher_id`, `group_name` único por profesor, `active_block` inicialmente 1 y regla de salidas `enforce_exit`. |
| `class_block` | `group_id, block_no` | Número de bloque dentro de la clase, título y estado de archivo. |
| `enrollment` | `group_id, student_id` | Una inscripción por pareja de clase y alumno. |
| `review_plan` | `group_id, block_no` | Ponderaciones de errores y solicitudes, texto del plan y última actualización. |
| `written_exam` | `id` | Examen presencial, bloque, alumno inscrito, nota entre 0 y 100 con hasta dos decimales y fecha. |

### Contenido y video

```mermaid
erDiagram
    class_block ||--o{ lesson : contiene
    lesson ||--o| lesson_draft : prepara
    lesson ||--o{ lesson_release : publica
    lesson_release ||--|{ bank_question : ofrece
    bank_question ||--|{ accepted_answer : acepta
    bank_question ||--o{ common_error : explica
    lesson ||--o{ lesson_video : presenta
    lesson_video ||--o{ video_viewing : registra
    app_user ||--o{ video_viewing : confirma
```

| Tabla | Clave primaria | Qué registra |
|---|---|---|
| `lesson` | `id` | Sesión estable dentro del bloque. `lesson_no` identifica el lugar original. `display_order` cambia al reordenar. `current_version` vale 0 hasta la primera publicación. |
| `lesson_draft` | `lesson_id` | Borrador docente en JSON y fecha de actualización. Admite contenido incompleto. |
| `lesson_release` | `lesson_id, version_no` | Título, instrucciones, tiempos, cuotas de apartados, tamaños de práctica y examen, indicador de banco separado y fecha de publicación. |
| `bank_question` | `id` | Versión, banco, consigna, tema, dificultad, tipo, apartado, opciones JSON, reglas de comparación, habilidad, objetivo, tipo de error y apartado de refuerzo. |
| `accepted_answer` | `question_id, variant_no` | Variante de respuesta válida. La primera se muestra como referencia. |
| `common_error` | `question_id, error_no` | Respuesta errónea específica y explicación asociada. |
| `lesson_video` | `id` de tipo UUID en texto | Sesión, proveedor, identificador remoto, nombre, huella, bytes recibidos, estado y publicación. El archivo reside fuera de la base. |
| `video_viewing` | `video_id, student_id` | Fecha en que se registró el video como visto. Es una confirmación del cliente. |

### Trabajo y revisión

```mermaid
erDiagram
    app_user ||--o{ learning_attempt : realiza
    lesson_release ||--o{ learning_attempt : recibe
    learning_attempt ||--|{ attempt_item : selecciona
    bank_question ||--o{ attempt_item : aparece
    attempt_item ||--o{ review_request : origina
    attempt_item ||--o| answer_decision : requiere
    learning_attempt ||--o| activity_incident : registra
```

| Tabla | Clave primaria | Qué registra |
|---|---|---|
| `learning_attempt` | `id` | Alumno, sesión, versión, actividad, apartado actual y total, inicio, cierre, anulación y tiempo de estudio estimado mediante pulsos. |
| `attempt_item` | `attempt_id, question_id` | Posición única en el intento. Respuesta y acierto se guardan juntos. `pending_review` indica una corrección provisional. |
| `answer_decision` | `attempt_id, question_id` | Profesor, aceptación o rechazo, incorporación como variante y fecha. |
| `activity_incident` | `attempt_id` | Motivo de salida, fecha y revisión docente. El intento anulado conserva su selección. |
| `review_request` | `id` | Ejercicio concreto que motivó el repaso, fecha de solicitud y fecha de atención opcional. |

## Cómo se conserva el historial

- **Normalización.** Las tablas de inscripción y de ejercicios por intento resuelven relaciones de muchos a muchos. Cada variante y cada error específico ocupan su propia fila. El tema del repaso se obtiene desde la pregunta. Las opciones, los tiempos y las cuotas por apartado se guardan como listas u objetos JSON. El título y tamaño de práctica actuales se mantienen también en `lesson` por compatibilidad con la primera entrega.
- **Publicación.** Guardar un borrador conserva la versión vigente. Publicar crea una versión y un banco nuevos en una sola transacción. Si un alumno ya comenzó, los siguientes pasos usan la versión de su último intento válido. El video se vincula a la sesión estable y se reemplaza por separado.
- **Notas.** Un examen cerrado cuenta una vez resueltas todas sus respuestas pendientes. Aprueba cuando `aciertos × 100 ≥ preguntas × 80`. El historial se ordena por entrega y desempata por identificador. El progreso cuenta sesiones distintas aprobadas sobre 30. Aprobar una sola con 4 de 5 aciertos da 80 % en el examen y 3 % de progreso redondeado.
- **Concurrencia.** El servidor bloquea la fila del alumno para iniciar, responder, entregar, decidir o anular. Dos pestañas recuperan la misma selección. El bloqueo del grupo ordena las publicaciones y los movimientos. Las claves compuestas impiden repetir una pregunta o una posición en un intento.
- **Límites.** La aplicación controla inscripción, perfiles, bloqueo por clase y solicitudes repetidas. Hay hasta 30 posiciones por bloque incluyendo borradores y sesiones archivadas. Archivar conserva el historial. Un bloque debe permanecer activo.

## Migraciones

Flyway aplica los scripts de [migración](../backend/src/main/resources/db/migration) en orden. V1 y V2 crean identidad y academia. V3 agrega autorizaciones. V4 convierte cada sesión previa en su primera versión y vincula sus preguntas e intentos. V5 registra videos y V6 incorpora informes y tiempo de estudio. V7 agrega la configuración ordenada de apartados de práctica en `lesson_release.practice_sections_json`. Los intentos anteriores quedan con `practice_step` y `practice_total` iguales a 1. V8 añade las etiquetas docentes opcionales y el destino del refuerzo a cada pregunta sin alterar las versiones anteriores. Las modificaciones futuras reciben otro número.

El perfil local usa H2 en modo Oracle en `./data/yeff` relativo al directorio de ejecución. Las pruebas usan H2 en memoria. La prueba `ContentMigrationTest` verifica la actualización desde V2 hasta V8 con respuestas ya calificadas. Falta comprobar el comportamiento en Oracle real.
