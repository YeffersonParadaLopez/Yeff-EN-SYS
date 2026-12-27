# Cómo preparar y desplegar la academia

El paquete incluye la página web, el servidor Java, las migraciones, las 30 sesiones cifradas, el lanzador de Docker y la configuración de Nginx. Podés probarlo sin contratar servicios. GitHub Actions prepara el paquete y lo prueba. Publicar en un servidor es un paso manual independiente.

## Elegí dónde probar

| Objetivo | Comando en Linux | Qué datos usa |
|---|---|---|
| Practicar en tu copia de Git | `bash iniciar.sh --docker` | H2 y videos en el volumen local de Docker |
| Abrir el paquete compilado con Java 21 | `bash iniciar.sh` | H2 y videos en la carpeta `data/` junto al JAR |
| Probar el despliegue en tu equipo | `bash deploy.sh ensayo` | H2 temporal y certificado de prueba. Se eliminan al finalizar |
| Servir la academia en Internet | `bash deploy.sh desplegar` | Oracle y los archivos del servidor configurado |

Para las dos primeras opciones abrí [la academia local](http://127.0.0.1:8080) después del arranque. Usá dos perfiles del navegador para probar los roles. En un teléfono, localhost corresponde al propio teléfono. Evitá exponer H2 o el puerto 8080 a la red.

## Qué instalar para desplegar

En el servidor Linux usá un usuario con acceso al motor local de [Docker Engine](https://docs.docker.com/engine/install/) y sus complementos [Compose](https://docs.docker.com/compose/install/linux/) 2.17 o posterior y [Buildx](https://docs.docker.com/build/concepts/overview/). Se usan Bash, GNU coreutils, tar, sed, grep, curl, certificados de confianza y OpenSSL 3. En Ubuntu, `sudo apt install curl ca-certificates openssl unzip` cubre las utilidades que suelen faltar. Los contenedores ya incluyen Nginx y Java. Para usar la copia del repositorio necesitás también [Git](https://git-scm.com/install/linux).

Revisá los costes y cuotas de servidor, tráfico, dominio, base, copias y videos frente al objetivo de USD 20 al mes. Confirmá el espacio de disco, los límites de memoria y las conexiones disponibles. El paquete ya compilado ahorra la compilación de Java y React en servidores pequeños.

## Paso 1. Obtener una versión probada

- **Desde Git**, actualizá `develop` con `git pull --ff-only origin develop` estando en esa rama. Comprobá `git status --short --branch` y anotá `git rev-parse HEAD`. El lanzamiento construye la imagen a partir de esos archivos.
- **Desde el paquete**, iniciá sesión en GitHub y abrí [las compilaciones de develop](https://github.com/YeffersonParadaLopez/Yeff-EN-SYS/actions/workflows/verificar.yml?query=branch%3Adevelop). Entrá en la ejecución verde de tu revisión y descargá el archivo `Yeff-EN-SYS-…` de Artifacts. Extraelo en una carpeta vacía, entrá en ella y ejecutá `sha256sum --check SHA256SUMS`. Si hay un error, detenete. La suma sirve para detectar archivos dañados. Obtené siempre el paquete del repositorio de la academia.

Para probar el mismo recorrido de GitHub Actions en tu equipo, ejecutá desde la carpeta que contiene `deploy.sh` lo siguiente.

```bash
bash deploy.sh ensayo
```

El ensayo usa solo `127.0.0.1` en los puertos 18080 y 18443. Comprueba el certificado de prueba, Nginx, la página, la conexión con la base temporal, el inicio de una sesión web y la descarga del banco cifrado. Esperá el mensaje **Ensayo correcto**. Este paso funciona sin tu clave privada y sin Oracle. En un clon, `bash scripts/oracle-check.sh` comprueba aparte las migraciones, los permisos, las notas y los informes en una instancia desechable de Oracle Free.

## Paso 2. Preparar el servidor una sola vez

1. Reservá un dominio, apuntá su registro DNS A a la dirección IPv4 del servidor y prepará un certificado TLS válido para ese dominio. El proxy de esta configuración escucha en IPv4. Permití los puertos 80 y 443 para la web, restringí el acceso administrativo y mantené privados Oracle y el puerto 8080. Durante el piloto restringí la entrada a los equipos de prueba.
2. Prepará un esquema Oracle dedicado a la academia con cuota y permisos para las tablas, restricciones, índices y secuencias de Flyway. Conservá hasta cinco conexiones disponibles. En Autonomous seleccioná [JDBC Thin con TLS sin wallet](https://docs.oracle.com/en/cloud/paas/autonomous-database/serverless/adbsb/connect-jdbc-thin-tls.html). Restringí los orígenes a tu servidor. Si tu servicio exige mTLS con wallet, esta configuración requiere adaptación antes de publicar.
3. Desde el servidor ejecutá el asistente con el mismo usuario que hará las actualizaciones. El comando no publica ni crea recursos en la nube.

```bash
bash deploy.sh configurar
```

Ingresá el dominio en minúsculas, el JDBC con TCPS en una línea sin espacios, el esquema y las contraseñas. Un ejemplo ficticio de dirección es `jdbc:oracle:thin:@tcps://oracle.example.org:1522/academia_low`. También se acepta el descriptor `jdbc:oracle:thin:@(description=…)` con TCPS, host y servicio. Usá el valor de tu proveedor y conservá la validación de identidad del servidor. Para los videos, pulsá Enter sin el ID de biblioteca si vas a usar el disco. Guardá tus credenciales en un gestor de contraseñas.

El asistente crea `$HOME/.config/yeff` con permisos 700. Para elegir otra ubicación, exportá `YEFF_HOME` con la misma ruta absoluta fuera del proyecto en todos los comandos. La carpeta `secretos/` contiene archivos privados en texto plano con permisos 600. Solo la aplicación monta esa carpeta en modo lectura. La carpeta `data/` conserva videos locales. La carpeta `tls/` es para Nginx. Excluí los secretos del repositorio, los paquetes y los logs.

Instalá en el servidor los dos archivos que te proporcione tu emisor de certificados. Cambiá las rutas de origen del ejemplo por las reales. El archivo de la clave TLS debe ser legible por Nginx sin introducir una contraseña. Es distinto de la clave para abrir las 30 sesiones.

```bash
destino="${YEFF_HOME:-$HOME/.config/yeff}/tls"
install -m 600 /ruta/al/fullchain.pem "$destino/fullchain.pem"
install -m 600 /ruta/al/privkey.pem "$destino/privkey.pem"
bash deploy.sh verificar
```

La verificación revisa permisos, formato de conexión, vigencia, dominio, cadena y clave del certificado, configuración de Compose y sintaxis de Nginx. Mantiene cerrados los puertos y deja intacta la configuración en uso. Las credenciales Oracle y el acceso de red se comprueban al arrancar. El script no emite ni renueva certificados.

## Paso 3. Publicar una versión autorizada

Con la configuración validada y las copias preparadas, ejecutá en el servidor lo siguiente.

```bash
bash deploy.sh desplegar
bash deploy.sh estado
```

El primer comando prepara la imagen, aplica automáticamente las migraciones pendientes, espera la respuesta de la aplicación y comprueba HTTPS desde el propio servidor. Solo el proxy expone puertos al anfitrión. El servicio reinicia con Docker salvo que lo hayas detenido. La actualización recrea los contenedores e interrumpe las sesiones activas. Si falla el arranque revisá el estado antes de abrir el tráfico. No hay reversión automática de migraciones.

Desde otra red comprobá la redirección a HTTPS y la ruta `/api/health/ready`. Debe responder con `{"status":"UP"}`. Iniciá sesión como **profesor**. Una vez creado el profesor, cambiá su contraseña desde **Mi cuenta** y retirá el archivo `secretos/YEFF_ADMIN_PASSWORD` del servidor. Ya no se necesita al reiniciar con esa base. No hay recuperación por correo.

La base local y Oracle son instalaciones independientes. Abrí una clase vacía y, en **Sesiones → Importar → Elegir clave privada**, seleccioná el archivo del bloque desde tu computadora. Revisá y guardá los 30 borradores. La clave queda fuera del servidor. Para otras clases usá **Copiar desde otro bloque**. Seguí el [manual](manual.md) para matricular a un alumno ficticio, publicar una lección y comprobar la nota y el informe.

Antes de habilitar cuentas reales, verificá cookies Secure y HttpOnly, cierre de sesiones, aislamiento entre grupos, dispositivos y reproducción de video. Acordá la política de conservación de datos, autorizaciones y revisión de incidentes. Probá las copias y la restauración en un entorno separado.

## Videos y prueba de Bunny Stream

Los videos locales se guardan como archivos MP4 en `data/videos`. Se accede mediante rutas autenticadas que admiten peticiones parciales. Cada fragmento de 4 MiB se registra después de escribirlo. Si se interrumpe la carga, elegí nuevamente el archivo sin editar. El identificador para reanudar usa nombre, tamaño, fecha y muestras del inicio y el final. El servidor comprueba la cabecera y el tamaño. La vista previa del profesor permite verificar la reproducción. No se transcodifica en local. Un reemplazo deja la copia previa fuera de circulación. Revisá el espacio disponible porque se conservan archivos sustituidos e incompletos.

Para el proveedor externo se necesitan la biblioteca numérica, la clave de API y la clave de autenticación del reproductor. El asistente las guarda juntas en los archivos privados de la aplicación. El servidor firma cada permiso de carga y solicita un video sin identificar al alumno. El cliente sube por TUS. El reproductor se abre solo al pedir la lección y recibe una URL temporal de 15 minutos. La confirmación de visualización la hace el estudiante. No certifica atención ni impide grabar la pantalla.

Antes de conectar la biblioteca revisá la red Volume, la restricción de orígenes, la autenticación de inserciones y la protección de las URL directas de la CDN. Deshabilitá accesos públicos alternativos y opciones de IA. Probá un MP4 H.264/AAC, salida 360p, 480p y 720p, reanudación, cambio de red, expiración y contenido no publicado. Medí el tiempo entre iniciar reproducción y el primer fotograma en conexión estable y en móvil, con caché fría y caliente. La meta de tres segundos en la red del alumnado sigue pendiente. Referencias de implementación de Bunny Stream sobre [cargas reanudables](https://bunny.net/docs/stream/tus-resumable-uploads), [firma de reproducción](https://bunny.net/docs/stream/token-authentication) y [estados](https://bunny.net/docs/stream/webhooks).

## Mantenimiento y recuperación

- Cada día de uso comprobar estado del servicio, errores de autenticación, espacio de video, disponibilidad de la base y última copia correcta. No registrar respuestas o contraseñas en los sistemas de monitoreo.
- Semanalmente revisar incidentes, autorizaciones y borradores. Mensualmente probar la restauración en un entorno aislado, revisar dependencias y consumo. Ajustar frecuencia y objetivos de recuperación con la academia.
- Antes de actualizar, respaldar, registrar la versión de la base y probar migraciones en copia. Si falla, detener escrituras, conservar el estado para diagnóstico y probar recuperación de la pareja de ejecutable y base previamente verificada en otro directorio o esquema. No ejecutar una versión vieja sobre una migración nueva sin validación.
- Para H2 seguir [el procedimiento cifrado](respaldo.md). Para Oracle y Bunny preparar y ensayar sus propias copias, con los identificadores de la biblioteca y sus videos. Cambiar las claves cuando se revoque una autorización.

- Para renovar el certificado programá la renovación con tu emisor. El directorio `acme/` está disponible para el desafío HTTP una vez funcionando Nginx. Tras instalar ambos archivos actualizados en `tls/`, ejecutá `bash deploy.sh recargar` y comprobá la nueva fecha de vencimiento desde otra red.
- Para actualizar conservá la versión anterior y las copias verificadas. Usá una carpeta nueva para el paquete siguiente o actualizá el clon limpio con Git. Mantené el mismo usuario y `YEFF_HOME`. Repetí `verificar`, `desplegar` y las pruebas externas en una ventana sin alumnos conectados.
- Para instalaciones manuales desde el repositorio se conservan las plantillas `deploy/yeff.service` y `deploy/academia.conf`. El procedimiento con Docker prescinde de una instalación adicional de systemd o Nginx para Yeff.
