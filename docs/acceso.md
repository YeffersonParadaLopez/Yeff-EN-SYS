# Acceso a la academia

## Guía del profesor

1. Elegí una clase y abrí **Accesos**. Las cuentas con solicitudes aparecen primero. Usá **Actualizar** para ver las últimas novedades.
2. Elegí un alumno. En **Ver actividad** podés consultar sus 30 eventos de acceso más recientes. **Mi actividad** muestra los de tu propia cuenta. Las horas se presentan en la zona de Honduras.
3. Para limitar el acceso, elegí **Activar control** y confirmá. Esta opción es individual, empieza desactivada y cierra las sesiones existentes. Tu cuenta docente permanece fuera del control por navegador.
4. Pedile al alumno que ingrese, escriba un nombre breve como «Mi teléfono» y pulse **Solicitar autorización**. Verificá su identidad en clase y compará el código completo en ambas pantallas. No apruebes basándote solo en el nombre del dispositivo.
5. Elegí **Autorizar** o **Reemplazar**. Al confirmar, se conserva un único navegador, se cancelan las demás solicitudes y se cierran las sesiones previas. El alumno debe volver a ingresar con su contraseña.
6. **Rechazar** descarta una solicitud sin interrumpir al navegador autorizado. **Revocar acceso** anula la autorización y cierra las sesiones. **Desactivar control** borra las autorizaciones y vuelve a permitir el ingreso con contraseña desde cualquier navegador.

| Acción | Qué cambia |
|---|---|
| Suspender cuenta | Se bloquea el ingreso y se cancelan las solicitudes en espera. Se conserva la autorización ya concedida. |
| Reactivar cuenta | Se habilita el acceso según las reglas vigentes. |
| Cerrar sesiones | Se invalidan las sesiones anteriores en la siguiente petición. El alumno puede volver a identificarse. |
| Restablecer contraseña | Se fija una contraseña de 12 a 128 caracteres, se invalidan las sesiones y se eliminan autorizaciones y solicitudes. Entregala por un canal privado. |
| Mi cuenta → Cambiar contraseña | El titular verifica la anterior y elige una distinta. Se invalidan las sesiones y las solicitudes pendientes. |

Estas acciones conservan los resultados y las inscripciones. El servidor verifica que el alumno pertenece al grupo y al docente. Si una cuenta llegara a compartirse entre profesores, queda fuera de este panel hasta definir quién administra la cuenta global.

## Guía del alumno

Ingresá con tu usuario y tu contraseña. Si aparece el campo **Nombre del dispositivo**, usá un nombre que reconozcas. Evitá datos personales. Pedí autorización, mostrá el código al profesor e ingresá de nuevo tras su aprobación. La solicitud dura 24 horas. Hay un máximo de tres simultáneas. Si cerrás la página, podés recuperar el código desde ese navegador al volver a ingresar.

Conservá las cookies de la academia en tu navegador habitual. El modo privado, borrar las cookies, cambiar de perfil o usar otro teléfono pueden requerir una nueva autorización. Si perdés el dispositivo, pedile al profesor que revoque el acceso y restablezca tu contraseña.

## Contrato y datos

| Ruta de la API | Resultado |
|---|---|
| POST `/api/auth/login` con `username`, `password` y `deviceName` opcional | 200 con perfil autorizado, 401 con credenciales inválidas, 428 si falta nombrar el navegador, 202 con `confirmation` si espera autorización, 429 al superar límites. |
| GET `/api/teacher/groups/{group}/access` | Cuentas de la clase, estado, regla individual y navegadores vigentes. |
| POST `/api/teacher/groups/{group}/access/{student}` | Campo `action` con SUSPEND, REACTIVATE, CLOSE_SESSIONS, RESET_PASSWORD con `newPassword`, ENABLE_CONTROL, DISABLE_CONTROL, APPROVE, REJECT o REVOKE. Las tres últimas usan `deviceId`. Una modificación confirmada devuelve 204. |
| GET `/api/teacher/groups/{group}/access/{student}/events` | Eventos recientes del alumno. |
| GET `/api/teacher/access/events` | Eventos recientes del propio profesor. |

Todas las escrituras exigen el token obtenido mediante GET `/api/auth/csrf`. Cada inicio de sesión válido rota el identificador de sesión y el token CSRF. El servidor vuelve a verificar el estado, la versión de la credencial y la autorización del navegador en cada petición autenticada. Una operación ya iniciada puede terminar mientras se invalida la cuenta.

La migración `V3__access.sql` agrega la regla individual a `app_user`, las solicitudes y aprobaciones a `browser_access` y la bitácora a `access_event`. Se bloquea la fila de la cuenta al aprobar o sustituir, y una restricción única impide dos navegadores aprobados simultáneos. El registro guarda fecha, operación, cuenta y actor. Un fallo de ingreso a una cuenta existente carece de actor verificado. Las contraseñas, claves, direcciones IP y cadenas de agente de usuario se excluyen de la bitácora. La limitación de intentos utiliza IP y usuario en memoria durante ventanas de cinco minutos.

## Límites y operación

- La cookie opaca contiene 32 bytes aleatorios y se limita a `/api`. Tiene `HttpOnly` y `SameSite=Strict`. El servidor guarda un resumen SHA-256. El código visible de ocho caracteres solo sirve para contrastar solicitudes. La autorización vence 180 días después de solicitarla.
- En producción usá HTTPS y `SERVER_SERVLET_SESSION_COOKIE_SECURE=true` para marcar ambas cookies como `Secure`, incluso detrás de un proxy TLS. La prueba HTTP queda restringida al equipo local. Consultá los [atributos de Set-Cookie en MDN](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie).
- El mecanismo reconoce un perfil del navegador. Copiar el perfil o compartir credenciales y cookies puede permitir su uso desde otro equipo. Una autorización tampoco identifica a quién está frente a la pantalla.
- Se evaluó [WebAuthn, sección 6.1.3 de W3C](https://www.w3.org/TR/webauthn-3/#sctn-credential-backup). Una credencial sincronizable puede existir en varios equipos. Las credenciales vinculadas a un autenticador exigirían inscripción, recuperación segura y pruebas de compatibilidad. WebAuthn queda fuera de esta implementación.
- Las solicitudes vencidas dejan de ser válidas y se depuran al procesar el siguiente ingreso restringido de esa cuenta. Los eventos persisten aunque solo se muestren 30. Antes del piloto con menores se debe definir la retención de los eventos y datos de registro, y comprobar la eliminación que corresponda.
