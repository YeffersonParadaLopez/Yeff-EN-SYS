# Prueba local de 30 alumnos

**Resultado del 27 de diciembre de 2026.** Los 30 alumnos completaron el recorrido. El panel docente mostró una nota por alumno, todas de 4/5 y cada una con un intento distinto. Se procesaron 360 acciones de alumno y 660 solicitudes HTTP. Hubo cero errores HTTP y cero fallos de validación.

## Duración por acción

| Acción | Muestras | p50 (ms) | p95 (ms) | Máximo (ms) |
|---|---:|---:|---:|---:|
| Iniciar sesión | 30 | 1050,1 | 1263,2 | 1291,3 |
| Consultar sesiones | 30 | 54,9 | 107,9 | 109,2 |
| Iniciar la práctica | 30 | 115,9 | 161,3 | 175,8 |
| Contestar una pregunta | 150 | 61,2 | 142,1 | 188,6 |
| Iniciar el examen | 30 | 83,2 | 134,8 | 144,2 |
| Entregar el examen | 30 | 83,2 | 95,8 | 96,8 |
| Verificar el progreso | 30 | 32,0 | 44,1 | 47,8 |
| Cerrar sesión | 30 | 40,1 | 43,8 | 46,4 |

El p95 de inicio de sesión fue de 1263,2 ms. De 30 inicios, al menos 29 terminaron en ese tiempo o menos. La autenticación fue el tramo más lento. El ensayo mantuvo el algoritmo de contraseñas y el grupo de cinco conexiones JDBC de la aplicación.

La parte concurrente duró 2,586 segundos, con una media de 255,18 solicitudes HTTP por segundo durante ese intervalo breve. La JVM acumuló 10,39 segundos de tiempo de CPU en varios núcleos. El máximo residente del proceso Java, incluido el arranque y la preparación, fue de 390,9 MiB.

Como referencia, una primera corrida con el JAR anterior (huella abreviada `fa0fa934fd14`) también verificó 30 notas y cero errores. El p95 fue de 741,8 ms al ingresar y 53,2 ms al entregar. Las condiciones de carga del equipo y los ejecutables difieren, de modo que esos tiempos solo ilustran la variabilidad observada.

## Cómo repetirlo

Usá Python 3.10 o posterior y Java 21. Para generar el ejecutable desde cero también necesitás Node y Maven según la guía de instalación. Desde la raíz del proyecto ejecutá lo siguiente. Si ya compilaste la versión que querés probar, podés omitir la primera línea.

```bash
bash scripts/compilar.sh
python3 scripts/carga-local.py
```

El script usa la biblioteca estándar de Python. Rechaza argumentos, copia el JAR a un directorio temporal y levanta una JVM propia en `127.0.0.1`, en un puerto que asigna el sistema. Se conecta directamente al proceso local, sin proxy ni redirecciones. Utiliza H2 en memoria en modo Oracle, descarta las variables de conexión externas y crea contraseñas efímeras. Cierra el proceso y elimina el directorio temporal al finalizar. En Linux, si detecta menos de 1 GiB disponible, se detiene antes de lanzar Java.

La salida muestra la huella del JAR, los recursos disponibles, los recuentos y las latencias. La prueba devuelve un código de salida distinto de cero si hay errores, falta algún recorrido o el panel docente no refleja las 30 notas esperadas.

## Método de medición

1. Se prepara una clase ficticia con la plantilla de saludos, se matriculan 30 cuentas y se verifica el total. Este trabajo queda fuera de los tiempos.
2. Cada alumno usa una conexión HTTP y cookies propias. Una barrera libera a los 30 clientes juntos en cada una de las 12 rondas. Las cinco preguntas de práctica se contestan en cinco rondas separadas. El examen se entrega completo, con una respuesta deliberadamente incorrecta para comprobar el límite de 80 %.
3. Se mide cada acción desde la liberación del cliente hasta recibir y validar la respuesta. Cada escritura incluye obtener el token CSRF, igual que en la aplicación. Se calculan los percentiles de las acciones correctas ordenando las duraciones y tomando el rango superior entero de la fracción por el número de muestras. La tasa de error HTTP divide las solicitudes fallidas por las enviadas.
4. El profesor comprueba las notas después del intervalo medido. Si un alumno falla, se registra la etapa y se lo excluye de las rondas siguientes. El informe conserva el tamaño real de cada muestra.

## Entorno y límites

- Linux, OpenJDK 21.0.13.1, Python 3.12.16 y 9 CPU lógicas visibles. El cliente y el servidor compartieron equipo. La memoria dinámica de Java quedó limitada con `-Xms48m -Xmx448m`. El máximo residente también incluye memoria fuera del heap.
- La huella SHA-256 del ejecutable medido fue `af91ac0008e9bc3d1d17d8ca93110ea4ff262faab33de4fe3f44661cdc7cd119`. Esta tabla documenta una corrida. La carga simultánea del equipo y el calentamiento de Java cambian los tiempos.
- La medición cubre la API local con datos ficticios. Quedan fuera el navegador, las redes móviles, HTTPS, el almacenamiento en disco, la instancia Oracle y la reproducción o carga de video. El resultado tampoco establece una capacidad sostenida ni el tiempo de arranque de un video.
- Antes del piloto conviene repetir el recorrido en un entorno autorizado equivalente al alojamiento elegido, con el límite de conexiones previsto. Medir por separado el inicio del video, la espera de conexiones y el consumo de memoria durante una sesión completa.

## Repetición sobre el ejecutable de ocho migraciones

El JAR de la entrega 0.2.0 con SHA-256 `60819c9b81598350344c006aaecd225936391f4c4a5e47d43576b66fae55ce55` volvió a completar 30 de 30 recorridos con 30 calificaciones correctas y 660 solicitudes sin error. El p95 de ingreso fue de 941,1 ms y el de entrega de 54,3 ms. El máximo residente de la JVM llegó a 437,2 MiB. Las diferencias entre ejecuciones breves varían con el entorno.
