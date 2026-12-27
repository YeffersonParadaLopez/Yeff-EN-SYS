# Yeff-EN-SYS

**Parte 1 · De una clase vacía a la primera nota**

Aplicación de desarrollo local para una academia de inglés. Un profesor crea una clase, inscribe a un alumno ficticio y publica una sesión. El alumno practica, se evalúa y puede pedir ayuda. El profesor ve el resultado y atiende la solicitud.

Usá cuentas ficticias. Esta versión todavía necesita validación antes de un piloto con alumnos.

## Probar en Linux

Si recibiste el paquete ejecutable, extraelo y abrí una terminal dentro de la carpeta que contiene `yeff.jar`. Con Java 21 instalado, ejecutá `bash iniciar.sh`.

Para compilar desde GitHub necesitás JDK 21, Maven 3.9, Node.js 24 y npm. Desde la raíz del repositorio, en la rama de trabajo, ejecutá lo siguiente.

```bash
bash scripts/compilar.sh
bash scripts/iniciar.sh
```

El primer arranque pide que elijás una contraseña local de 12 a 128 caracteres para **profesor**. No aparece en pantalla al escribirla. Cuando veás `Started YeffApplication`, abrí [la academia local](http://127.0.0.1:8080). Dejá la terminal abierta. Para detenerla usá Ctrl+C.

El archivo `frontend/index.html` se sirve a través del proyecto compilado. Los dos archivos iniciales vacíos de HTML y CSS de la raíz se conservaron y no se usan para arrancar la aplicación.

## Recorrido de prueba

1. Como **profesor**, presioná **Crear clase** y después **Agregar alumno**. Elegí un nombre ficticio y una contraseña distinta.
2. En **Sesiones**, presioná **Nueva sesión** y **Usar plantilla**. Revisá las diez preguntas, cinco por intento. Podés escribir otras consignas y variantes. **Publicar sesión** deja la actividad disponible para la clase. En esta versión no se puede modificar después.
3. En una ventana privada del navegador, abrí la misma dirección y entrá con la nueva cuenta. La ventana normal conserva el perfil del profesor.
4. Completá la práctica. Para rellenar un espacio escribí solo la palabra que falta. En las frases completas de la plantilla, omití el punto final. Probá **Pedir repaso en clase** incluso si acertaste.
5. Volvé a tus sesiones e iniciá la evaluación. Con 4 de 5 aprobás. Con 3 de 5 tenés que completar ejercicios de los temas fallados antes de repetir.
6. Actualizá la ventana del profesor. En **Alumnos**, seleccioná el nombre para ver el historial. Una sesión aprobada representa 1 de 30, es decir, 3 % redondeado. La nota del examen puede ser 80 %. Abrí **Repasos** para atender la solicitud.
7. El círculo con tu inicial abre **Mi cuenta**, donde podés cambiar tu contraseña o cerrar sesión.

La plantilla pública contiene ejercicios originales de demostración. Usala para probar el flujo y reservá los exámenes reales para bancos privados validados.

## Cómo se construyó

| Parte | Qué resuelve | Dónde verlo |
|---|---|---|
| 01 | Qué hace cada usuario y cómo lo comprobamos | [Requisitos y viabilidad](docs/01-alcance.md) |
| 02 | Dónde se decide una nota y qué se guarda si falla la conexión | [Arquitectura y diagramas](docs/02-arquitectura.md) |
| 03 | Cómo se relacionan alumno, pregunta, intento y resultado | [Modelo y diccionario](docs/03-datos.md) |
| 04 | Qué se intercambia entre el navegador y el servidor | [Contrato de API](docs/04-api.md) |
| 05 | Cómo pasamos de un tema presencial a una práctica corta | [Guía de la actividad](docs/curriculo.md) |
| 06 | Cómo se comprobaron los resultados y qué sigue pendiente | [Verificación y mantenimiento](docs/05-verificacion.md) |

React y TypeScript muestran las vistas. Spring Boot, Spring Security y JDBC aplican los permisos, las transacciones y las reglas de evaluación. Flyway crea las tablas. El perfil local usa H2 persistente en modo Oracle. No se consumen servicios de IA.

El código de identidad está en [identity](backend/src/main/java/hn/yeff/identity). El [módulo académico](backend/src/main/java/hn/yeff/academic) incluye la selección y la calificación. Las [pantallas](frontend/src) llaman a la API del mismo origen. Para editar la interfaz en caliente, mantené el servidor abierto y ejecutá `cd frontend && npm run dev` en otra terminal.

## Verificar cambios

```bash
bash scripts/verificar.sh
```

El script instala las versiones del archivo de bloqueo, corre Vitest, compila, ejecuta JUnit y prueba el JAR en Playwright. La primera ejecución puede descargar Chromium. Para utilizar un navegador instalado, definí `CHROMIUM_PATH` con la ruta completa del ejecutable. Las pruebas usan una base en memoria y el puerto 18083.

## Límites de esta parte

- Un bloque inicial por grupo y hasta 30 sesiones. Las sesiones publicadas son accesibles y las posiciones vacías aparecen bloqueadas. Quedan pendientes alternar bloques, mantener borradores entre visitas, versionar ediciones, duplicar y archivar.
- Una práctica escrita y un examen comparten banco. El servidor rota según historial y distribuye temas y dificultad en los empates. Un banco pequeño obliga a repetir preguntas. Falta validar la equivalencia pedagógica entre pruebas.
- Se aceptan variantes explícitas, se normalizan mayúsculas y espacios y se conserva la puntuación. Las respuestas que no coinciden cuentan como incorrectas. La revisión humana de textos abiertos se incorporará antes de usarlos con alumnos.
- El refuerzo termina al responder todas sus preguntas. Sigue pendiente exigir dominio dentro de cada apartado configurable. Hoy un intento abierto se recupera al volver. El navegador pierde las respuestas de examen sin entregar si se recarga.
- Quedan pendientes la sesión completa con video, las herramientas avanzadas de cuentas y dispositivos, la política de salidas, los informes y la validación con 30 alumnos. No hay despliegue público.
