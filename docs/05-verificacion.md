# Verificación de la versión local 0.2.0

## Resultados del 27 de diciembre de 2026

Se usaron Linux, Java 21, Spring Boot 3.5.16, Node.js 24, H2 en modo Oracle y Chromium. Las identidades son ficticias. El JAR entregado se compiló después de borrar los recursos estáticos de la compilación previa.

| Área | Verificación |
|---|---|
| JUnit y Spring | 32 pruebas. Estado del servicio y de la base, autenticación, CSRF, separación de usuarios, revocación de navegadores y de sesiones, documentación privada, selección, calificación, incidentes, versiones, migración con datos antiguos y entregas simultáneas. |
| Vitest y React Testing Library | 4 pruebas de interfaz. Incluyen acceso, contraseña, decisión del servidor y tamaño del banco. |
| Playwright | 7 recorridos. Aprobación al 80 %, refuerzo tras el 60 %, cambios de bloque y versión, salida con revisión docente, apartados importados y video con reportes. También se comprueba el rechazo de una clave incorrecta, la carga de 30 borradores ficticios, la reapertura sin clave y la copia a una segunda clase. El recorrido de video usa peticiones HTTP con sesiones independientes. |
| Banco privado | Se desbloquearon e importaron 30 sesiones desde el panel en Chromium. Se verificó que la clave no viajaba en las peticiones y que fue posible copiar el bloque a una segunda clase sin la clave. Una cuenta ficticia completó 90 apartados y 30 evaluaciones por API con 585 respuestas seleccionadas. El panel devolvió 30 sesiones aprobadas y el informe registró 30 notas. El ensayo comprueba el recorrido con las claves del banco. No valida la calidad lingüística ni el tiempo real de aprendizaje. |
| Video | Un MP4 H.264 sintético de dos segundos y 640 × 360 se cargó y reprodujo en la vista previa local. Se verificaron por separado la reanudación, los rangos de bytes, el rechazo de offsets incorrectos y el bloqueo al cambiar de bloque. No se midió el inicio en la red de un alumno. |
| Vistas | Panel de profesor a 1366 px de ancho, catálogo e informes a 390 px sin desbordamiento horizontal de la página. Alumno en Chromium con ventana de 390 × 844. Falta la prueba en dispositivos físicos. |
| Carga | [Ensayo de 30 alumnos](rendimiento.md) con 660 peticiones y ninguna petición fallida. |
| Recuperación | [Ensayo con H2 y copia cifrada](respaldo.md), incluidos rechazo de sobrescritura y archivo dañado. |
| Infraestructura | El diagnóstico de instalación tiene 11 casos y la configuración privada tiene 14. GitHub Actions ensaya el paquete con Nginx y HTTPS en localhost. El flujo de integración Docker usa Oracle Free con datos ficticios. La ejecución y su estado por revisión aparecen en GitHub Actions. Las plantillas del piloto requieren verificación en su servidor definitivo. |

El umbral se calcula sobre la fracción exacta. Java comprueba que una proporción sintética equivalente a 79,99 % se rechaza. Una prueba de 50 preguntas con igual ponderación no puede producir exactamente esa nota.

## Reproducir

```bash
bash scripts/verificar.sh
python3 scripts/carga-local.py
bash scripts/oracle-check.sh
bash scripts/test-requisitos.sh
bash scripts/test-configurar.sh
bash scripts/empaquetar.sh
bash dist/yeff/deploy.sh ensayo
```

El primer comando usa Maven 3.9, JDK 21 y Node 24. Busca Chromium en `CHROMIUM_PATH` o lo instala con Playwright. El segundo usa Python 3 y un proceso efímero en localhost. El tercero necesita Docker y descarga las imágenes. Los dos siguientes usan datos ficticios. Los dos últimos preparan el paquete y prueban el despliegue local con Docker, Compose, Buildx, OpenSSL y curl. No se incluye el material privado en las pruebas públicas. Para repetir la importación privada, usá una clase de ensayo sin posiciones ocupadas y la guía del paquete privado.

## Criterios pendientes para un piloto

- Revisión pedagógica de consignas, explicaciones, variantes y equivalencia de dificultad. Medición del tiempo de práctica y edición de las grabaciones por el docente.
- Conexión autorizada al proveedor de video, prueba de inicio y revocación. Verificación de Oracle Autonomous, copias y restauración en su entorno real.
- Prueba en celulares y conexiones habituales del alumnado. Revisión de privacidad y conservación de datos, plan de contingencia para la cuenta docente y autorización de publicación.
- Seguir el [plan de despliegue y mantenimiento](despliegue.md). Los cambios pasan por revisión en ramas de funcionalidad, integración en develop y preparación de versión antes de main.
