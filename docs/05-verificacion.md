# Verificación y operación · Parte 1

## Resultados locales del 27 de diciembre de 2026

Se probó el recorrido en Linux con Java 21, Spring Boot 3.5.16, Node.js 24 y Chromium 133. La carga y edición de las preguntas se hicieron en el navegador del profesor. La cuenta del alumno se usó en un contexto de navegador separado.

| Prueba | Resultado local |
|---|---|
| JUnit y Spring | 13 correctas. Cubren CSRF, cambio de contraseña, separación de roles y clases, límites de acceso, reglas de selección y de notas, intentos simultáneos y orden de entregas. |
| Vitest y React Testing Library | 4 correctas. Cubren visibilidad de contraseña, acceso fallido, nota decidida por el servidor y validación del tamaño del banco. |
| Playwright | 2 recorridos correctos. Se obtuvo 80 % directo y 60 % seguido de refuerzo y reintento al 80 %. Se pidió y atendió un repaso. |
| Vista adaptable | Profesor en 1366 × 768 y alumno en 390 × 844, ambos en Chromium. La segunda vista simula un móvil. |
| Arranque y recuperación | Se extrajo el ejecutable, se creó una clase ficticia, se cerró el servidor y se copió la carpeta. Se arrancó la copia y se verificaron el acceso y la clase. |

La prueba de 79,99 % usa una proporción sintética en Java para verificar el umbral sin redondeo. El editor admite hasta 50 preguntas y no reproduce esa proporción exacta. Las pruebas de concurrencia verifican dos solicitudes simultáneas. Sigue pendiente medir 30 usuarios.

## Entornos de desarrollo

**H2 local.** El lanzador escucha en 127.0.0.1 y guarda la base en la carpeta `data` del proyecto o del ejecutable. No se cifra esa copia. No publiques el puerto, no uses datos reales y no subas esa carpeta al repositorio. La recuperación de la clave del profesor aún no está implementada.

**Docker Compose.** Configuración preparada sin prueba de ejecución en esta entrega. Con Docker y Compose instalados, podés construir una instancia aislada. Su volumen es independiente del directorio local. Usá una clave nueva para esa instancia.

```bash
read -rsp 'Clave inicial del profesor: ' YEFF_ADMIN_PASSWORD
export YEFF_ADMIN_PASSWORD
docker compose up --build
unset YEFF_ADMIN_PASSWORD
```

**Oracle.** El perfil alternativo requiere un esquema de desarrollo vacío y separado, con permisos para crear las tablas, índices y secuencia. Configurá `SPRING_PROFILES_ACTIVE=oracle`, `YEFF_DB_URL`, `YEFF_DB_USERNAME`, `YEFF_DB_PASSWORD` y la contraseña inicial mediante el entorno del proceso. Ejecutá `java -jar backend/target/yeff.jar` directamente. El lanzador local fija el perfil local. El archivo de ejemplo solo enumera nombres. La ejecución sobre Oracle real y la conexión a Autonomous siguen pendientes. No apuntes las migraciones a una base compartida o de producción.

## Conservación y mantenimiento

1. Para una copia de prueba, detené el servidor de forma ordenada. Copiá la carpeta completa del paquete, incluida `data`, a una ubicación privada. Mantené el original sin cambios.
2. Para verificar la copia, iniciá el ejecutable desde esa segunda ubicación. Confirmá que podés entrar y consultar la clase. Cerralo antes de volver al original.
3. Para cada modificación de esquema, agregá una migración numerada. Probala en una copia restaurada y comprobá las cuentas, intentos y resultados. No apliques una versión previa del programa sobre un esquema nuevo sin verificar compatibilidad.
4. Antes del piloto, configurá y probá copias cifradas, restauración, monitoreo, recuperación del administrador y límites de acceso. Revisá el tratamiento de datos de menores, las sesiones y las políticas de conservación.
5. Antes de integrar cambios revisá las pruebas automáticas y los cambios en dependencias. Para una versión estable usá una rama de preparación desde `develop`. Conservá `main` para versiones aprobadas.

## Siguiente entrega propuesta

Completar la gestión de grupos y cuentas. El profesor podrá suspender y reactivar accesos, restablecer contraseñas y cambiar de bloque conservando resultados. El editor podrá guardar un borrador, previsualizarlo y publicar una revisión sin afectar intentos anteriores. La prueba principal será comprobar que dos clases reutilicen contenido y avancen a ritmos distintos.
