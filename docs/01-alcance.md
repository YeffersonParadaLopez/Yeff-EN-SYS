# Alcance del piloto local

El profesor necesita saber quién aprendió un tema, quién necesita refuerzo y quién quiere repasarlo aunque haya aprobado. La versión local recorre ese circuito con alumnos ficticios. La meta de uso escolar sigue siendo un bloque de 30 sesiones para unos 30 estudiantes.

## Cómo leer el proyecto

| Etapa | Qué cambia | Cómo verlo |
|---|---|---|
| 1. Fundamentos | Sesión segura, dos perfiles y base persistente | Entrá como profesor, cerrá sesión, volvé a entrar. |
| 2. Administración inicial | Grupo, cuenta e inscripción, banco y publicación | Creá una clase de prueba, un alumno y una sesión. |
| 3. Primera actividad | Corrección, evaluación, refuerzos y repaso | Comprobá que 4 de 5 aprueba, que 3 de 5 exige refuerzo y que la nota llega al profesor. |
| 4. Gestión avanzada | Dispositivos, incidentes, estadísticas y plan semanal | Probá las pestañas Accesos, Revisión e Informes. |
| 5. Bloque completo | Validación de las 30 sesiones, rendimiento y recuperación | Recorrido técnico verificado. Falta validación pedagógica y grabaciones. |
| 6. Producción autorizada | Oracle, video privado, servidor, dominio y HTTPS | Pendiente. |

Esta entrega cubre las funciones locales de las etapas 1 a 5. El alcance real y los resultados de prueba se anotan en el README. Los PDF docentes orientan los temas. No se publican grabaciones, datos del alumnado ni documentos de Drive.

## Historias y criterios de aceptación

| ID | Historia | Prueba de aceptación |
|---|---|---|
| ID-01 | Como profesor doy de alta a un alumno. | La cuenta queda inscrita en mi clase. El alumno no puede acceder a funciones docentes. No hay registro público. |
| AC-01 | Como profesor preparo una actividad. | Puedo escribir consignas, explicaciones, alternativas y cantidad. No se publica un banco insuficiente. |
| AC-02 | Como alumno veo mi contenido. | Una clase ajena no aparece y no se puede iniciar su actividad mediante la API. |
| PR-01 | Como alumno puedo practicar. | Veo la explicación después de contestar. Al evaluar, las soluciones permanecen en el servidor hasta la entrega. |
| EV-01 | Como alumno recibo una nota fiable. | Con preguntas de igual peso apruebo desde 80 % exacto. Reenviar el mismo intento no crea dos notas. |
| RF-01 | Como alumno refuerzo lo que fallé. | Tras reprobar, el servidor pide refuerzo de los temas fallados antes de otro examen. El intento anterior permanece. |
| RP-01 | Como alumno puedo pedir repaso incluso si acierto. | Repetir la solicitud no duplica una pendiente. El profesor puede atenderla sin alterar la nota. |
| IN-01 | Como profesor consulto el avance. | Se cuentan sesiones distintas aprobadas sobre 30. La nota del examen se muestra aparte. |
| OP-01 | Como responsable de la academia quiero recuperar mi trabajo. | Reiniciar el servidor local conserva las clases y los resultados. Se puede restaurar en un directorio nuevo desde una copia cifrada. |

## Criterios de operación

- Cambiar el bloque activo de una clase deja intactos los resultados anteriores y el acceso de las otras clases.
- Guardar un borrador o duplicar una sesión no publica sus respuestas. Una actualización conserva la versión de los intentos previos.
- Los dispositivos con control habilitado requieren aprobación. Revocar el acceso invalida las sesiones afectadas.
- Si la clase exige reinicio, una salida detectada invalida el intento activo y conserva apartados ya terminados. Una solicitud de repaso voluntario nunca altera la nota.
- Los resultados pendientes de revisión no cuentan en los promedios. El profesor puede priorizar los temas de clase, editar el plan y registrar pruebas presenciales.

## Viabilidad y límites

- Una aplicación y una base locales permiten probar el circuito sin contratar servicios. No se estiman precios ni se asume disponibilidad de planes gratuitos. Antes de contratar se verificará el objetivo de USD 20/mes, conexiones a Oracle, consumo de video, copias y restauración.
- La prueba de carga se realizó en local. El rendimiento del futuro servidor se medirá antes de usarlo con el grupo.
- La identificación se basa en una cookie aleatoria revocable por navegador. La [evaluación de WebAuthn](acceso.md) explica sus límites.
- Ocultar una pestaña es una señal ambigua. Una pestaña visible tampoco excluye otra pantalla o cámara. Se avisa antes del intento y las incidencias son revisables.
- La carga reanudable y la vista previa local funcionan sin proveedor externo. Quedan pendientes la validación de Bunny Stream y la medición del inicio de reproducción en una conexión real.
