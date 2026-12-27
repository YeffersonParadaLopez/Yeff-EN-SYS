# Cómo usar Yeff

## Profesor

### Preparar una clase

1. Ingresá con **profesor**. El botón con tu inicial abre **Mi cuenta**. Usalo para cambiar tu contraseña o cerrar sesión.
2. Pulsá **Crear clase**, asignale un nombre y seleccioná **Agregar alumno**. Para practicar usá un alias ficticio y una contraseña de prueba de al menos 12 caracteres. En **Accesos** podés cerrar sesiones, limitar el navegador autorizado y restablecer el acceso. Consultá [el procedimiento](acceso.md).
3. Cada clase recibe un bloque inicial. En **Sesiones** elegí el bloque que querés editar. Crear un bloque deja el actual en funcionamiento. **Activar bloque** cambia lo que puede abrir el grupo y conserva resultados previos. Archivar retira contenido de circulación. Restaurar un bloque no lo activa.
4. Para compartir material entre clases, usá **Duplicar** sobre una sesión, elegí grupo y bloque de destino, y revisá el borrador. El duplicado es independiente. No transfiere alumnos, calificaciones ni videos. Para distribuir un bloque completo elegí **Sesiones → Importar → Copiar desde otro bloque** en el grupo de destino. Se usa cada borrador existente o la versión publicada cuando no hay borrador. Se excluyen sesiones archivadas.

### Abrir el bloque cifrado

El bloque 1 incluye 30 sesiones con 883 consignas de práctica y 300 de evaluación. Para cargarlo una vez, elegí una clase de prueba y un bloque vacío. En **Sesiones → Importar → Elegir clave privada** seleccioná el archivo de clave que recibiste aparte. La contraseña de profesor tiene una función distinta. La aplicación muestra las sesiones disponibles. Guardalas como borradores y comprobá el contenido y los tiempos antes de publicar. Las grabaciones se agregan aparte.

Usá un navegador moderno desde localhost o HTTPS. El navegador abre el banco con Web Crypto y AES-256-GCM. Solo al confirmar la importación envía las sesiones y respuestas legibles al servidor de la academia para guardarlas en su base de datos. La clave no se transmite. El cifrado del archivo en Git no cifra la base local. Protegé el acceso a la computadora y hacé [copias cifradas](respaldo.md).

Mantené el archivo de clave fuera de la carpeta del proyecto. Cualquier persona con la clave puede abrir la versión pública cifrada, incluso si después se reemplaza el archivo. Si se pierde la clave, los contenidos que ya guardaste siguen en la base. Para una instalación vacía necesitarás la clave original o una copia recuperable de los datos.

### Crear e importar contenido

- **Nueva sesión** inicia una edición. **Usar plantilla** carga diez ejercicios ficticios de demostración. Reservá un bloque diferente si después querés importar treinta sesiones juntas.
- **Importar** acepta un arreglo JSON de sesiones o un CSV UTF-8 de práctica. El formato con variantes y cuotas se explica en [la API](04-api.md). La carga agrega sesiones en orden y valida el lote en una sola operación. Un bloque admite 30 posiciones. Revisá los borradores antes de publicarlos.
- Para una actividad breve usá un banco compartido. Para separar la prueba formal, agregá preguntas en **Evaluación**. Cada tema evaluado necesita ejercicios del mismo tema en **Práctica**. Hay hasta 200 preguntas por banco y 50 por intento. Para evitar repeticiones inmediatas prepará al menos dos tandas por banco y por apartado.
- Escribí una consigna por pregunta, tema, apartado, dificultad, explicación y respuestas permitidas. En selección y ordenamiento usá las opciones según la indicación del formulario. Registrá variantes como *kids* y *children* solo si ambas significan lo mismo en ese contexto. Las reglas de espacios, mayúsculas y puntuación son configurables. Los errores frecuentes pueden tener explicaciones propias.
- Asigná un nombre de apartado a todas las preguntas de práctica y marcá **Dividir la práctica por apartados**. Ajustá cantidades y orden. Si cambiás nombres después, revisá las cuotas. En **Etiquetas docentes y refuerzo** se puede dirigir un error de examen al apartado donde se practicó. Al publicar se comprueba que el tema esté presente allí.
- Revisá las instrucciones y la duración estimada. La vista previa permite ensayar el formulario. El orden y el historial de cada alumno determinan la selección definitiva. **Guardar borrador** conserva el trabajo privado. **Publicar sesión** crea una versión para quienes todavía no empezaron. Las calificaciones e intentos ya iniciados conservan su contenido original.
- **Video** carga un MP4 editado. Revisá imagen y sonido y elegí **Publicar video**. La grabación se administra aparte de las versiones escritas. Reemplazarla afecta a la sesión completa y vuelve a pedir confirmación para iniciar actividades. Se puede trabajar sin video mientras se prepara el material.

### Revisar resultados

**Alumnos** muestra sesiones aprobadas sobre 30. Una nota de 80 % en la primera sesión y un avance de 3 % son compatibles. Seleccioná un alumno para revisar su historial. Actualizá la vista después de una entrega.

**Revisión** permite aceptar una producción abierta, rechazarla o aceptarla y añadir una variante para las publicaciones posteriores. Solo las respuestas abiertas de examen desconocidas y sin error tipificado se envían a revisión. Si existe un borrador en edición, revisalo al incorporar variantes. La calificación definitiva llega tras resolver todas las pendientes.

**Repasos** reúne solicitudes voluntarias. Atenderlas no cambia la nota. **Informes** conserva por bloque los porcentajes, el primer y último intento, el número de refuerzos y el tiempo estimado. El filtro individual afecta al rendimiento y al historial de calificaciones. Los temas para planificar el repaso corresponden a la clase completa.

Para preparar la semana, definí cuánto pesa el número de alumnos que se equivocaron en su primera evaluación y cuánto pesa el número de alumnos con solicitudes pendientes. Se suman ambas cantidades ponderadas. Una persona puede contribuir a ambas señales. **Generar plan** propone hasta cinco temas prioritarios. Editá el texto, guardalo y usá **Imprimir**. Podés registrar notas de exámenes presenciales de 0 a 100 con dos decimales. Esas notas no desbloquean sesiones digitales.

### Salidas durante una actividad

El control es opcional por clase. Al activarlo en **Revisión**, el alumno recibe un aviso antes de comenzar. Si el navegador comunica que se ocultó la página, se recargó o se abandonó la actividad, se anula el intento en curso. Se conservan los apartados terminados y las sesiones aprobadas. El alumno puede iniciar un nuevo intento. Una desconexión por sí sola no anula la actividad. El cliente intenta reenviar el aviso pendiente al reconectarse o antes de comenzar de nuevo en esa pestaña.

Una incidencia puede deberse a una llamada, un cambio de aplicación o un fallo del dispositivo. Escuchá al alumno y marcá el caso como revisado. Esa acción no restaura el intento ni prueba fraude. Un navegador no garantiza detectar una salida abrupta sin conexión, un segundo teléfono, una captura de pantalla ni todas las aplicaciones. El tiempo de estudio estima actividad visible con pulsos de 20 segundos y deja de contar ante inactividad prolongada.

## Alumno

1. Ingresá con los datos del profesor. Si el navegador pide autorización, escribí un nombre corto para el dispositivo, mostrá el código al profesor y volvé a ingresar una vez aprobado.
2. En **Mis sesiones** comprobá el bloque y la clase. Las posiciones bloqueadas todavía no están disponibles. Abrí **Indicaciones y video** para revisar el trabajo. Si hay video, miralo y confirmá cuando terminés.
3. Elegí **Practicar**. Contestá y pulsá **Comprobar**. Leé la explicación y avanzá. Al terminar cada apartado, volvé a tus sesiones para continuar con el siguiente.
4. Iniciá la evaluación y entregá todas las respuestas juntas. Si se corta internet, mantené abierta la página y volvé a intentar sin recargar. Las respuestas de un examen sin enviar se quedan en esa página.
5. Con 80 % o más aprobás. Si quedó pendiente la revisión, esperá la decisión del profesor. Si te toca un refuerzo, usá **Repasar mis errores**, completá los ejercicios indicados y volvé a evaluarte.
6. Abrí **Resultados** y **Ver correcciones** para consultar una evaluación calificada. Si querés que el profesor explique un tema, usá **Pedir repaso en clase**, incluso si acertaste. Al terminar, cerrá sesión desde tu inicial.
