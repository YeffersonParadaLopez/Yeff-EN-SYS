# Parte 1 · De una clase vacía a la primera nota

El profesor necesita saber quién aprendió un tema, quién necesita refuerzo y quién quiere repasarlo aunque haya aprobado. El primer corte recorre ese circuito con alumnos ficticios. La meta de uso escolar sigue siendo un bloque de 30 sesiones para unos 30 estudiantes.

## Cómo leer el proyecto

| Etapa | Qué cambia | Cómo verlo |
|---|---|---|
| 1. Fundamentos | Sesión segura, dos perfiles y base persistente | Entrá como profesor, cerrá sesión, volvé a entrar. |
| 2. Administración inicial | Grupo, cuenta e inscripción, banco y publicación | Creá una clase de prueba, un alumno y una sesión. |
| 3. Primera actividad | Corrección, evaluación, refuerzos y repaso | Comprobá que 4 de 5 aprueba, que 3 de 5 exige refuerzo y que la nota llega al profesor. |
| 4. Gestión avanzada | Dispositivos, incidentes, estadísticas y plan semanal | Pendiente. |
| 5. Bloque completo | Validación de las 30 sesiones, rendimiento y recuperación | Pendiente. |
| 6. Producción autorizada | Oracle, video privado, servidor, dominio y HTTPS | Pendiente. |

Esta entrega cubre una primera versión de las etapas 1 a 3. El alcance real y los resultados de prueba se anotan en el README. Los PDF docentes orientan los temas. No se publican grabaciones, datos del alumnado ni documentos de Drive.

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
| OP-01 | Como responsable de la academia quiero recuperar mi trabajo. | Reiniciar el servidor local conserva las clases y los resultados. Antes del piloto se debe probar una restauración desde una copia cifrada. |

## Viabilidad y límites

- Una aplicación y una base locales permiten probar el circuito sin contratar servicios. No se estiman precios ni se asume disponibilidad de planes gratuitos. Antes de contratar se verificará el objetivo de USD 20/mes, conexiones a Oracle, consumo de video, copias y restauración.
- El navegador debe funcionar desde 360 px, con teclado y sin confiar en el cliente para determinar roles o calificar. Los datos de prueba deben ser ficticios. El objetivo de 30 alumnos concurrentes se medirá en un entorno autorizado.
- Una credencial sincronizada de WebAuthn puede usarse en más de un dispositivo. Para el piloto se evaluarán aprobación y revocación docente, sesiones activas y autenticadores compatibles.
- Ocultar una pestaña es una señal ambigua. Una pestaña visible tampoco excluye otra pantalla o cámara. Se prevén aviso previo, incidentes revisables y distinción entre abandono y fallo de red. El reinicio se limitará al intento activo.
- Los videos futuros se subirán desde el panel con autorización temporal y se reproducirán bajo demanda. Harán falta validación de acceso, carga reanudable, prueba de inicio en menos de tres segundos y alternativa de desarrollo local.
