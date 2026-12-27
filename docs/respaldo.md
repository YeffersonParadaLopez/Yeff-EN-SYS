# Respaldo y restauración local

Estos scripts sirven para el modo de desarrollo con H2 en archivo. Incluyen toda la carpeta elegida, desde `yeff.mv.db` hasta los videos locales, archivos ocultos y directorios vacíos. Oracle, Bunny Stream, un directorio multimedia configurado fuera de esa carpeta y las variables de entorno requieren planes de respaldo propios.

## Antes de empezar

- Usá Bash, GNU coreutils, Python 3.10 o posterior y GnuPG 2.4 con `gpgconf` en Linux. Ejecutá los comandos desde la raíz de Yeff-EN-SYS con tu usuario habitual.
- Detené el servidor con Ctrl+C y esperá a que finalice. La [guía de H2](https://www.h2database.com/html/tutorial.html#backup_restore) explica las opciones de copia de la base. Los scripts intentan bloquear la base antes de leerla. Ese control complementa la parada del servidor.
- Confirmá cuál es la carpeta de datos de tu instalación. Si iniciaste desde la raíz, normalmente es `./data`. Al iniciar desde otro directorio, la ruta depende de dónde se ejecutó Java. En Docker, `/app/data` pertenece al volumen del servicio. Una carpeta local con el mismo nombre no representa automáticamente ese volumen.
- Usá una carpeta privada fuera del repositorio para guardar copias. Reservá, como mínimo, espacio equivalente a todo el origen más el margen para el empaquetado. Para restaurar hace falta espacio adicional para los datos recuperados.
- Elegí una frase exclusiva y larga. Guardala en tu gestor de contraseñas, separada del respaldo. Si la perdés, no hay un mecanismo de recuperación. Los scripts aceptan la frase por terminal sin mostrarla. Para automatizaciones, aceptan una línea por entrada estándar. Nunca pases la frase por argumentos ni la escribas en un comando que guarde el historial.

## Crear y verificar una copia

El siguiente ejemplo guarda una copia en tu carpeta personal. Ejecutalo en Bash con el servidor detenido.

```bash
umask 077
mkdir -p "$HOME/Respaldos-Yeff"
copia="$HOME/Respaldos-Yeff/yeff-$(date +%Y%m%d-%H%M%S).gpg"
bash scripts/respaldo.sh ./data "$copia"
```

El script pide la frase dos veces y exige al menos 16 caracteres. Lee la carpeta, calcula SHA-256 por archivo e incorpora un manifiesto al flujo tar. [GnuPG](https://www.gnupg.org/documentation/manuals/gnupg/Operational-GPG-Commands.html) cifra el flujo con AES-256. El archivo definitivo se crea después de descifrar y comprobar la copia temporal. Si el nombre ya existe, el script se detiene.

Para comprobar nuevamente la copia, por ejemplo después de trasladarla a otro medio, usá la ruta real en la variable `copia`. En la misma terminal ya quedó definida.

```bash
bash scripts/restaurar.sh --verificar "$copia"
```

El modo de comprobación verifica la integridad del mensaje de GnuPG, el inventario, el tamaño y el resumen de cada archivo. No escribe archivos restaurados. Conservá otra copia cifrada fuera del equipo y probá periódicamente una restauración completa.

## Restaurar sin sobrescribir

1. Detené el servidor. Conservá los datos actuales y elegí una carpeta nueva dentro de una ubicación privada.
2. Restaurá allí la copia. El destino final solo aparecerá si todas las comprobaciones terminan bien.
3. Abrí la aplicación desde la carpeta de ensayo con la misma versión del JAR que generó los datos. Así podés probar la copia sin modificar la instalación habitual.

```bash
jar=$(realpath -e backend/target/yeff.jar) &&
  ensayo=$(mktemp -d "$HOME/yeff-recuperacion.XXXXXXXX") &&
  bash scripts/restaurar.sh "$copia" "$ensayo/data" &&
  test -s "$ensayo/data/yeff.mv.db" &&
  (
    cd "$ensayo" &&
      env -i PATH="$PATH" HOME="$HOME" java -Xmx448m -jar "$jar" --server.address=127.0.0.1 --server.port=8090 --spring.profiles.active=local
  )
```

Ejecutá el ensayo sin variables de producción ni conexiones externas configuradas. Entrá en [la copia local](http://127.0.0.1:8090) con la contraseña que tenía el profesor en la fecha del respaldo. Verificá la clase, el alumnado, los intentos de evaluación y la reproducción de un video local. Después detené esta instancia. Conservá el original hasta validar la recuperación. Si decidís usar los datos recuperados como instalación principal, configurá el servidor para trabajar desde esa carpeta.

## Límites y prueba realizada

Los scripts rechazan enlaces, archivos especiales, rutas fuera del formato previsto y destinos existentes. El respaldo conserva contenido y estructura. No reproduce propietarios, permisos originales, atributos extendidos ni fechas de modificación tras la restauración. Los archivos recuperados quedan privados para la cuenta que ejecuta el script. Las carpetas temporales se retiran al salir de forma normal o tras una interrupción controlada. Un corte de energía puede dejar residuos en el disco. Protegé el equipo y el directorio de recuperación, donde los datos ya están descifrados.

El 27 de diciembre de 2026 se probó un ciclo completo en directorios privados temporales, con GnuPG 2.4.7 y una base H2 creada por el JAR. La prueba usó credenciales efímeras, una clase, una matrícula, un archivo de video ficticio de más de 3 MiB, un archivo oculto y una carpeta vacía. El contenido recuperado coincidió byte a byte. El segundo arranque reconoció la contraseña original del profesor y recuperó la clase y la matrícula. El archivo de video se verificó como datos binarios, sin reproducirlo.

También se comprobó el rechazo de una base abierta, una frase incorrecta, un archivo alterado, una copia truncada, un enlace simbólico y los intentos de sobrescribir una copia o un destino existentes. No se usaron datos reales.
