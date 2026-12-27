# Yeff-EN-SYS

**0.2.0 · Plataforma de práctica de inglés · Instalación local y despliegue con Docker**

Academia con paneles de profesor y alumno. Permite gestionar grupos, bloques y bancos por apartado, publicar lecciones con video, calificar evaluaciones al 80 %, asignar refuerzos y organizar la semana de repaso. Funciona sin IA ni servicios externos en modo local.

[Instalación en Linux Mint](docs/instalacion.md) · [Manual de uso](docs/manual.md) · [Accesos](docs/acceso.md) · [Respaldo cifrado](docs/respaldo.md) · [Despliegue HTTPS](docs/despliegue.md) · [Cambios](CHANGELOG.md)

Usá cuentas ficticias. Esta versión todavía necesita validación antes de un piloto con alumnos.

## Actualizar y arrancar en Linux

Desde la raíz de tu copia del repositorio, con el servidor detenido, ejecutá estos comandos.

```bash
git fetch origin
git switch develop
git pull --ff-only origin develop
bash scripts/requisitos.sh
```

El diagnóstico muestra lo que tenés instalado y cuáles paquetes ofrece tu versión de Linux. Guardá tus cambios locales antes de cambiar de rama. El modo `--ff-only` se detiene si hay historial divergente. No borres cambios para resolverlo.

Para la primera compilación usá una de estas opciones.

- **Java local** con JDK 21, Maven 3.9 o superior, Node 24 y npm. El lanzador compila, prueba y arranca el servidor. Si el ejecutable está actualizado, basta Java 21.
- **Docker** con Buildx y Docker Compose v2 o posterior. Si la cadena de compilación local no está disponible, el lanzador puede construir la aplicación en un contenedor. También podés elegirlo con `bash iniciar.sh --docker`.

Cada modo usa su propio almacenamiento. Mantené el modo que elegiste para seguir viendo los datos. Usá `bash iniciar.sh --local` para elegir Java sin recurrir a Docker. La primera compilación descarga dependencias. Si ya tenés información en la instalación anterior, conservá una [copia cifrada](docs/respaldo.md) antes de actualizar.

El primer arranque pide que elijás una contraseña local de 12 a 128 caracteres para **profesor**. No aparece en pantalla al escribirla. Cuando veás `Started YeffApplication`, abrí [la academia local](http://127.0.0.1:8080). Dejá la terminal abierta. Para detenerla usá Ctrl+C.

El archivo `frontend/index.html` se sirve a través del proyecto compilado. Los dos archivos iniciales vacíos de HTML y CSS de la raíz se conservaron y no se usan para arrancar la aplicación.

## Paquete listo para el servidor

[GitHub Actions](https://github.com/YeffersonParadaLopez/Yeff-EN-SYS/actions/workflows/verificar.yml?query=branch%3Adevelop) compila el proyecto, prueba el paquete por HTTPS y lo adjunta a cada ejecución exitosa. Para probarlo sin compilar, descargá el archivo de la revisión que elegiste, descomprimilo y ejecutá `bash iniciar.sh` con Java 21.

Para ensayar el despliegue en Linux, usá `bash deploy.sh ensayo` con Docker. El ensayo usa puertos locales y datos temporales. Para publicar, prepará el servidor, el dominio, el certificado y el esquema Oracle según la [guía de despliegue](docs/despliegue.md). Después de configurar y verificar, el comando es `bash deploy.sh desplegar`. GitHub no publica la academia automáticamente.

## Abrir las 30 sesiones por primera vez

1. Con la cuenta **profesor**, creá una clase. En **Sesiones → Importar** elegí un bloque con sus 30 posiciones libres.
2. Pulsá **Elegir clave privada** y seleccioná el archivo de clave que recibiste por separado. Guardalo fuera del repositorio y conservá una copia privada para otra instalación.
3. Revisá el listado y pulsá **Guardar como borradores**. Los contenidos se guardan en la base de esa instalación. En las siguientes entradas ya estarán disponibles para revisar y publicar desde **Editar**.
4. Para otra clase elegí **Importar → Copiar desde otro bloque**. Se conservan las clases separadas. No necesitás seleccionar la clave otra vez.

## Recorrido de prueba con la plantilla pública

1. Como **profesor**, presioná **Crear clase** y después **Agregar alumno**. Elegí un nombre ficticio y una contraseña distinta.
2. En **Sesiones**, presioná **Nueva sesión** y **Usar plantilla**. Revisá las diez preguntas, cinco por intento. Podés escribir otras consignas y variantes. **Publicar sesión** deja la actividad disponible para la clase. Las modificaciones posteriores generan versiones nuevas.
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

## Alcance y material del profesor

Se admite un bloque activo por clase y hasta 30 sesiones por bloque. El repositorio distribuye únicamente la versión cifrada del banco privado. La clave, los archivos originales, las grabaciones y los datos de alumnos permanecen fuera de Git. La plantilla de demostración es independiente.

El modo local usa H2 y videos MP4 en disco. La integración con Oracle Free se ensaya con Docker. Para usar Bunny Stream o el servidor de un piloto, revisá [la guía operativa](docs/despliegue.md). No hay despliegue público. El tiempo de 90 minutos es configurable y orientativo. Un navegador autorizado identifica una instalación con cookie y no garantiza un dispositivo físico único. Las salidas detectadas requieren interpretación docente.
