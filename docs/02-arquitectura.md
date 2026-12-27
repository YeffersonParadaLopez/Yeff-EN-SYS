# Decisión 001 · Un servidor modular

Para 30 estudiantes y un profesor, el costo de desplegar y coordinar varios servicios supera la ventaja de escalarlos por separado. Una aplicación Spring Boot sirve la API y los archivos de React. Las operaciones que cambian una nota y sus refuerzos pueden compartir una transacción. Si el volumen de video o informes crece, medir primero dónde se produce la espera.

## C4 · Contexto

```mermaid
flowchart TD
    P["Profesor"] -->|"Publica y consulta resultados"| Y["Yeff-EN-SYS"]
    A["Alumno"] -->|"Practica, entrega y pide repaso"| Y
    Y -.->|"Futuro acceso temporal"| B["Bunny Stream"]
```

## C4 · Contenedores

```mermaid
flowchart TD
    UI["React y TypeScript en el navegador"] -->|"JSON, cookie y token CSRF"| API["Spring Boot en Java 21"]
    API -->|"JDBC y migraciones Flyway"| DB[("H2 local u Oracle por perfil")]
    UI -.->|"Futuro reproductor HLS"| BS["Bunny Stream"]
    API -.->|"Futura autorización de video"| BS
```

Las líneas discontinuas representan integraciones futuras. En desarrollo Vite reenvía las solicitudes de API al servidor local. El paquete ejecutable reúne cliente y servidor en el mismo origen.

## Responsabilidades

- Identidad administra credenciales, sesión y controles por perfil. El alumno nunca envía su identidad como autoridad sobre una entrega.
- Académico conoce grupos, inscripciones, sesiones, preguntas, intentos y solicitudes. La estructura inicial usa un bloque por grupo. La nota nace en el servidor.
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

## Estados académicos de la primera versión

```mermaid
stateDiagram-v2
    [*] --> Practica
    Practica --> Evaluacion: Actividades completadas
    Evaluacion --> Aprobada: Al menos 80 %
    Evaluacion --> Refuerzo: Menos de 80 %
    Refuerzo --> Evaluacion: Temas pendientes completados
    Aprobada --> [*]
```

Pedir repaso es independiente del estado. En una fase posterior se añadirán revisión humana de respuestas abiertas, versiones de contenido y bloqueo de bloques por clase.
