# Operación local y preparación del piloto

## Entorno actual

El lanzador fija el perfil local y escucha en el equipo del profesor. Dos perfiles de navegador en esa computadora permiten ensayar los dos roles. Un teléfono de la clase no puede conectarse al localhost de la computadora. No abras el puerto al exterior. La primera ejecución guarda la cuenta docente en H2. Reiniciar el mismo directorio conserva los datos. Conservá la clave en un gestor. No hay recuperación por correo.

### Contenedores

Para una prueba independiente desde la raíz con Docker Compose, ejecutá lo siguiente en Bash. El volumen de la aplicación es distinto de la carpeta local. Evitá arrancar ambos servicios al mismo tiempo en el mismo puerto.

```bash
read -rsp 'Contraseña inicial para el profesor ' YEFF_ADMIN_PASSWORD
export YEFF_ADMIN_PASSWORD
docker compose up --build
unset YEFF_ADMIN_PASSWORD
```

El comando `bash scripts/oracle-check.sh` levanta una prueba desechable de Oracle Database Free y del JAR compilado en Docker. No lee las credenciales de producción. Crea una red interna, una base de prueba y contenedores efímeros que retira al finalizar. Necesita espacio para las imágenes y capacidad para ejecutar Oracle. Esta prueba comprueba la compatibilidad SQL del recorrido elegido. La disponibilidad y los límites de Autonomous se validan aparte.

### Multimedia

Los videos locales se guardan como archivos MP4 en `data/videos`. Se accede mediante rutas autenticadas que admiten peticiones parciales. Cada fragmento de 4 MiB se registra después de escribirlo. Si se interrumpe la carga, elegí nuevamente el archivo sin editar. El identificador para reanudar usa nombre, tamaño, fecha y muestras del inicio y el final. El servidor comprueba la cabecera y el tamaño. La vista previa del profesor permite verificar la reproducción. No se transcodifica en local. Un reemplazo deja la copia previa fuera de circulación. Revisá el espacio disponible porque se conservan archivos sustituidos e incompletos.

Para el proveedor externo se necesitan la biblioteca numérica, la clave de API y la clave de autenticación del reproductor. Configuralas juntas como variables de entorno del servidor indicadas en [el ejemplo](../.env.example). El servidor firma cada permiso de carga y solicita un video sin identificar al alumno. El cliente sube por TUS. El reproductor se abre solo al pedir la lección y recibe una URL temporal de 15 minutos. La confirmación de visualización la hace el estudiante. No certifica atención ni impide grabar la pantalla.

Antes de conectar la biblioteca revisá la red Volume, la restricción de orígenes, la autenticación de inserciones y la protección de las URL directas de la CDN. Deshabilitá accesos públicos alternativos y opciones de IA. Probá un MP4 H.264/AAC, salida 360p, 480p y 720p, reanudación, cambio de red, expiración y contenido no publicado. Medí el tiempo entre iniciar reproducción y el primer fotograma en conexión estable y en móvil, con caché fría y caliente. La meta de tres segundos en la red del alumnado sigue pendiente. Referencias de implementación de Bunny Stream sobre [cargas reanudables](https://bunny.net/docs/stream/tus-resumable-uploads), [firma de reproducción](https://bunny.net/docs/stream/token-authentication) y [estados](https://bunny.net/docs/stream/webhooks).

## Paso a un entorno de pruebas privado

Solo tras la autorización del titular. Nada en este repositorio contrata servicios, registra un dominio ni publica una instalación automáticamente.

1. Comprobar coste de cómputo, almacenamiento, dominio, tráfico, impuestos y copias frente al objetivo mensual de USD 20. Validar disponibilidad de la base, cuotas, conexiones, renovación y retención. No dar por garantizado un nivel gratuito.
2. Usar un servidor Linux de pruebas con Java 21, Nginx y un usuario de sistema `yeff` sin privilegios. Permitir únicamente HTTPS, validación del certificado y administración restringida. La base y el puerto 8080 quedan privados. Servir el JAR probado y su suma SHA-256 desde `/opt/yeff`, sin permisos de escritura para el servicio.
3. Preparar un esquema vacío dedicado a la academia y una conexión cifrada al servicio Oracle. Verificar la cadena de confianza, la modalidad TLS de la cuenta y el controlador. Si la cuenta requiere mTLS, validar el wallet y sus dependencias aparte antes de continuar. Nunca incluir el wallet en Git. Probar Flyway sobre un esquema de prueba con permisos para sus tablas, índices y secuencias. El máximo de conexiones es cinco y el mínimo inactivo es uno. Ajustar solo tras medir el límite real.
4. Crear `/etc/yeff/academia.env` con propietario root y modo 600. Usar las variables de base del ejemplo y `YEFF_ADMIN_PASSWORD` únicamente para inicializar. Configurar Bunny solo si está autorizado. El servicio [yeff.service](../deploy/yeff.service) usa el perfil Oracle. Revisar la configuración efectiva, instalar en systemd y comprobar el arranque. Retirar la variable inicial tras crear el profesor. Conservar la clave de acceso de forma privada. La base H2 no se copia directamente a Oracle. Para un piloto limpio importar únicamente el banco revisado.
5. Configurar DNS y emitir el certificado. Reemplazar el dominio de ejemplo en [academia.conf](../deploy/academia.conf) y verificar las rutas de certificados antes de habilitarla. Probar con `nginx -t`. Habilitar la renovación automática y probarla. Las cabeceras reenviadas solo deben proceder del proxy local. Revisar los límites con alumnos que compartan una IP.
6. Comprobar en privado el acceso como ambos perfiles, las cookies con Secure y HttpOnly, el cierre de sesiones y la denegación a grupos ajenos. Ensayar el primer bloque completo sin datos personales. Verificar las copias independientes de Oracle y videos con una restauración aislada. Documentar resultados antes de considerar el uso real.
7. Acordar la autorización y la política de conservación con los responsables de la academia. Definir quién revisa accesos, resultados e incidentes y cómo se eliminan datos al vencer el plazo. No habilitar cuentas reales hasta cerrar estas comprobaciones y aprobar el despliegue.

## Mantenimiento y recuperación

- Cada día de uso comprobar estado del servicio, errores de autenticación, espacio de video, disponibilidad de la base y última copia correcta. No registrar respuestas o contraseñas en los sistemas de monitoreo.
- Semanalmente revisar incidentes, autorizaciones y borradores. Mensualmente probar la restauración en un entorno aislado, revisar dependencias y consumo. Ajustar frecuencia y objetivos de recuperación con la academia.
- Antes de actualizar, respaldar, registrar la versión de la base y probar migraciones en copia. Si falla, detener escrituras, conservar el estado para diagnóstico y probar recuperación de la pareja de ejecutable y base previamente verificada en otro directorio o esquema. No ejecutar una versión vieja sobre una migración nueva sin validación.
- Para H2 seguir [el procedimiento cifrado](respaldo.md). Para Oracle y Bunny preparar y ensayar sus propias copias, con los identificadores de la biblioteca y sus videos. Cambiar las claves cuando se revoque una autorización.
