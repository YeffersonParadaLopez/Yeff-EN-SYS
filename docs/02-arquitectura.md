# Decisión 001 · Un servidor modular

Para 30 estudiantes y un profesor, el costo de desplegar y coordinar varios servicios supera la ventaja de escalarlos por separado. Una aplicación Spring Boot sirve la API y los archivos de React. Las operaciones que cambian una nota y sus refuerzos pueden compartir una transacción. Si el volumen de video o informes crece, medir primero dónde se produce la espera.

## C4 · Contexto

```mermaid
flowchart TD
    P["Profesor"] -->|"Publica y consulta resultados"| Y["Yeff-EN-SYS"]
    A["Alumno"] -->|"Practica, entrega y pide repaso"| Y
    Y -.->|"Acceso temporal opcional"| B["Bunny Stream"]
```

## C4 · Contenedores

```mermaid
flowchart TD
    UI["React y TypeScript en el navegador"] -->|"JSON, cookie y token CSRF"| API["Spring Boot en Java 21"]
    API -->|"JDBC y migraciones Flyway"| DB[("H2 local u Oracle por perfil")]
    UI -.->|"Reproductor externo"| BS["Bunny Stream"]
    API -.->|"Autorización de video"| BS
```

Las líneas discontinuas representan integraciones opcionales pendientes de validación externa. En desarrollo Vite reenvía las solicitudes de API al servidor local. El paquete ejecutable reúne cliente y servidor en el mismo origen.

## Responsabilidades

- Identidad administra credenciales, sesión y controles por perfil. El alumno nunca envía su identidad como autoridad sobre una entrega.
- Académico conoce grupos, inscripciones, sesiones, preguntas, intentos y solicitudes. Cada grupo mantiene varios bloques y activa uno. La nota nace en el servidor.
- El cliente presenta el paso actual y valida el formulario antes del envío. El servidor repite las validaciones de negocio. No se utilizan modelos ni servicios de IA.
- JDBC de Spring permite revisar las consultas y restricciones de este primer modelo. El perfil local usa H2 en modo Oracle. La compatibilidad real de la migración requiere pruebas separadas en Oracle.

## Secuencia de una entrega

```mermaid
sequenceDiagram
    actor A as Alumno
    participant C as React
    participant S as Spring Boot
    participant D as Base de datos
    A->>C: Entregar
    C->>S: Identificador del intento y respuestas
    S->>D: Verificar titular y estado
    alt Intento ya calificado
        D-->>S: Resultado registrado
    else Intento válido y abierto
        S->>S: Comparar respuestas y aplicar el umbral exacto
        S->>D: Guardar resultado y cerrar el intento
    end
    S-->>C: Resultado y explicaciones
    C-->>A: Mostrar nota y siguiente paso
```

Si se pierde la respuesta de red después de confirmar la transacción, el identificador del intento permite consultar el resultado ya guardado. El examen posterior al refuerzo tiene un identificador distinto.

## Estados académicos

```mermaid
stateDiagram-v2
    [*] --> Practica
    Practica --> Practica: Apartado siguiente
    Evaluacion --> Revision: Respuesta abierta desconocida
    Revision --> Aprobada: Al menos 80 %
    Revision --> Refuerzo: Menos de 80 %
    Practica --> Evaluacion: Actividades completadas
    Evaluacion --> Aprobada: Al menos 80 %
    Evaluacion --> Refuerzo: Menos de 80 %
    Refuerzo --> Evaluacion: Temas pendientes completados
    Aprobada --> [*]
```

Pedir repaso es independiente del estado. Anular un intento mantiene el avance del último apartado completado. El docente revisa la incidencia sin modificar la nota.

## Casos de uso y límites de acceso

```mermaid
flowchart TD
    P[Profesor] --> C([Administrar clases y navegadores])
    P --> E([Editar y publicar contenido])
    P --> R([Resolver dudas y revisar evaluaciones])
    P --> I([Planificar repasos])
    A[Alumno] --> L([Consultar el bloque activo])
    A --> W([Practicar y evaluarse])
    A --> D([Pedir repaso])
    W --> F([Completar refuerzo si corresponde])
    D -.-> R
    R -.-> I
```

## Modelo de dominio UML

```mermaid
classDiagram
    Clase "1" --> "*" Inscripcion
    Inscripcion "*" --> "1" Alumno
    Clase "1" --> "*" Bloque
    Bloque "1" --> "0..30" Sesion
    Sesion "1" --> "*" Version
    Sesion "1" --> "*" Video
    Version "1" --> "*" Pregunta
    Alumno "1" --> "*" Intento
    Intento "*" --> "1" Version
    Intento "1" --> "*" Respuesta
    Respuesta "*" --> "1" Pregunta
```

El módulo de medios separa la carga local y la autorización externa. La base conserva los identificadores y permisos. El módulo de informes obtiene agregados desde intentos calificados y cuenta personas distintas. Las consultas de profesor filtran por titular de la clase. Las rutas del alumno verifican la inscripción, el bloque activo y el titular del intento.

## Sistema visual

El prototipo de referencia está en [Figma](https://www.figma.com/design/UVywU0V4KG3W8ziPxCsa2v). La interfaz usa Manrope local, azul para las acciones principales, verde para aprobación y ámbar para refuerzo. Los estados incluyen texto. El alumno ve una cuadrícula de sesiones y una actividad a la vez. El docente selecciona una clase y luego la tarea. Las tablas anchas permiten desplazamiento local. Al imprimir se conserva el texto del plan de repaso.
