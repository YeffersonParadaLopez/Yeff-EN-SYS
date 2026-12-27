# Abrir Yeff-EN-SYS en Linux Mint

Para trabajar con `git pull` te recomiendo **Docker**. Docker prepara Java y Node dentro del contenedor. Si preferís instalar las herramientas de desarrollo, podés [compilar con Java](#alternativa-con-java). Usá una terminal normal, sin `sudo`.

### Si solo querés abrir el paquete compilado

Desde [GitHub Actions](https://github.com/YeffersonParadaLopez/Yeff-EN-SYS/actions/workflows/verificar.yml?query=branch%3Adevelop) elegí una ejecución verde de `develop` e iniciá sesión para descargar su archivo `Yeff-EN-SYS-…`. Descomprimilo en una carpeta nueva. El único entorno de ejecución que se necesita en Mint para esta variante es [Java 21 JRE](https://adoptium.net/temurin/releases/?version=21&os=linux). En el Gestor de software buscá `openjdk-21-jre`. Desde la carpeta que contiene `yeff.jar`, ejecutá estos comandos.

```bash
sha256sum --check SHA256SUMS
java -version
bash iniciar.sh
```

Si alguna suma falla, detenete y descargá de nuevo el paquete desde el repositorio. El acceso es el del paso 4. Guardá `data/` de forma privada. Este paquete se actualiza descargando otra compilación. Para actualizar con Git usá la opción siguiente.

## 1. Conseguí el proyecto

Comprobá si tenés Git con `git --version`. Si falta, buscá el paquete `git` en el Gestor de software de Mint. Podés consultar la [guía oficial de Git para Linux](https://git-scm.com/install/linux).

**Primera descarga**. Desde una carpeta donde todavía no exista `Yeff-EN-SYS`, ejecutá lo siguiente.

```bash
git clone --branch develop https://github.com/YeffersonParadaLopez/Yeff-EN-SYS.git
cd Yeff-EN-SYS
```

**Si ya tenés una copia**, abrí la terminal en la carpeta que contiene `iniciar.sh`. Para arrancar esa versión, pasá al paso 2. Para actualizarla, detené el servidor con Ctrl+C y revisá `git status --short --branch`. Si aparecen archivos modificados, guardá tus cambios antes de continuar. Conservá una copia de tus datos antes de actualizar.

```bash
git fetch origin
git switch develop
git pull --ff-only origin develop
```

Si Git indica que las ramas se separaron, detenete y revisá el historial antes de seguir. Evitá borrar tus cambios.

## 2. Revisá qué está disponible

```bash
bash scripts/requisitos.sh
```

El asistente consulta versiones, comprueba el acceso al motor de Docker local y lee la caché de paquetes. No instala programas, cambia permisos ni arranca la aplicación. Al final indica qué comando podés usar. Si ves **Docker listo**, pasá al paso 4. Alcanza con completar una de las dos opciones. El código de salida es 0 si detecta alguna disponible y 1 si faltan requisitos en ambas.

## 3. Si te falta Docker

El motor **Docker Engine** ejecuta la aplicación. **Buildx** prepara la imagen y **Compose v2 o superior** usa la configuración del proyecto. El asistente identifica la base de Mint usando los datos del sistema. Si aparece «sin identificar», revisá la edición en Información del sistema antes de elegir paquetes.

### Paquetes de tu distribución

Buscá los paquetes en el Gestor de software. La disponibilidad depende de la base y las fuentes habilitadas. `apt-cache policy` muestra la versión candidata y el origen de cada paquete sin instalarlo. Podés revisar la [referencia de APT](https://manpages.debian.org/stable/apt/apt-cache.8.en.html).

| Edición | Qué revisar |
|---|---|
| Mint con base Ubuntu | `apt-cache policy docker.io docker-cli docker-buildx docker-compose-v2` |
| [LMDE](https://www.linuxmint.com/download_lmde.php) con base Debian | `apt-cache policy docker.io docker-cli docker-buildx docker-compose` |

1. Buscá `docker.io` para el motor. Según la distribución, el cliente `docker` puede venir incluido o en `docker-cli`.
2. Revisá `docker-buildx` y el paquete de Compose de tu base. El nombre `docker-compose` también se usó para la versión 1. La prueba definitiva es que funcione **`docker compose version`**, con espacio y versión 2 o superior.
3. Si aparece «sin candidato», revisá el Gestor de actualizaciones. La caché puede estar desactualizada o el paquete puede faltar en tu edición. Evitá usar paquetes de otra distribución o versión para completar la lista.
4. Cuando estén disponibles los paquetes compatibles de una misma fuente, instalalos desde el gestor y repetí el diagnóstico. Revisá los cambios que propone antes de autorizarlos.

### Si ya usás el repositorio de Docker CE

Mantené el mismo proveedor para el motor, el cliente y los complementos. Comprobá sus paquetes con este comando.

```bash
apt-cache policy docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```

No mezcles esta familia con `docker.io` ni combines fuentes de Ubuntu y Debian. Si ya hay contenedores o datos, pedí ayuda antes de quitar paquetes o cambiar de proveedor. Docker advierte que Mint como derivada de Ubuntu carece de soporte oficial. En LMDE la base es Debian. Nunca uses el nombre en clave de Mint para configurar una fuente de Ubuntu o Debian. Consultá las guías oficiales de [Ubuntu](https://docs.docker.com/engine/install/ubuntu/), [Debian](https://docs.docker.com/engine/install/debian/), [Compose](https://docs.docker.com/compose/install/linux/) y [Buildx](https://docs.docker.com/reference/cli/docker/buildx/version/) según corresponda.

### Si Docker está instalado y el diagnóstico falla

| Mensaje | Siguiente comprobación |
|---|---|
| Motor sin respuesta | Consultá `systemctl is-active docker` o, en modo sin privilegios, `systemctl --user is-active docker`. Revisá con quien administra el equipo si está detenido. |
| Permiso denegado | Consultá `id -nG`. En una instalación convencional, [el grupo docker otorga privilegios equivalentes a root](https://docs.docker.com/engine/install/linux-postinstall/). Evaluá el [modo sin privilegios](https://docs.docker.com/engine/security/rootless/) con quien administra el equipo. Si ya te autorizaron, cerrá la sesión de Linux y volvé a entrar. |
| Sin conexión local confirmada | Revisá `docker context ls`, `DOCKER_HOST` y `DOCKER_CONTEXT`. El asistente solo consulta el motor mediante un socket Unix local. Evitá iniciar el proyecto con un contexto remoto. |

No ejecutes el proyecto con `sudo` ni abras los permisos de `/var/run/docker.sock`. No compartas la salida completa de `docker info`, las direcciones privadas de repositorios ni credenciales.

## 4. Arrancá la academia

```bash
bash iniciar.sh --docker
```

La primera compilación necesita Internet para descargar imágenes y dependencias. Esperá mientras pasan las pruebas. Cuando se solicite, elegí y repetí una contraseña de 12 a 128 caracteres para el usuario **profesor**. Al escribirla no se ve en pantalla.

Cuando aparezca `Started YeffApplication`, abrí [la academia local](http://127.0.0.1:8080). Dejá la terminal abierta mientras practicás. Para detenerla, presioná Ctrl+C. Para volver, repetí el mismo comando desde la misma carpeta. Seguí con el [manual de uso](manual.md).

**Tus datos** quedan en el volumen de Compose `academia-local` de ese proyecto. Cambiar el nombre de la carpeta o el contexto de Docker puede seleccionar otro volumen. Si el servidor vuelve a pedirte una contraseña inicial y ya tenías cuentas, detenelo y verificá el modo y el volumen antes de continuar. Evitá borrar volúmenes. La [guía de respaldo local](respaldo.md) cubre la carpeta `./data` de Java. El volumen de Docker requiere su propia copia.

## Alternativa con Java

Para compilar en tu equipo usá [JDK 21](https://adoptium.net/temurin/releases/?version=21), [Maven 3.9 o superior](https://maven.apache.org/install.html) y [Node.js 24 con npm](https://nodejs.org/en/download). Revisá primero las versiones disponibles en Mint con `apt-cache policy openjdk-21-jdk maven nodejs npm`. Si son insuficientes, consultá los enlaces oficiales. El lanzador también admite Node 22 desde 22.12 dentro de esa rama.

```bash
java -version
javac -version
mvn -v
node --version
npm --version
bash scripts/requisitos.sh
```

Las primeras tres comprobaciones deben indicar Java 21. Si Maven indica otra versión de Java, revisá que `JAVA_HOME` apunte al directorio del JDK 21. Si aparece **Java listo**, ejecutá lo siguiente.

```bash
bash iniciar.sh --local
```

El primer acceso es el del paso 4. En esta modalidad los datos quedan en `./data`. Si ya existe un `backend/target/yeff.jar` actualizado, basta Java 21. Para volver a ver las mismas clases, seguí usando `--local`.
