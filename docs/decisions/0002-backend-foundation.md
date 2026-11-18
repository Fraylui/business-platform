# 0002. Base del servidor

**Estado:** aceptada · 2026-11-18

## Contexto

El Documento Maestro define un monolito modular con seguridad desde el diseño e historial que no se puede alterar.

## Decisión

| Tema | Elección | Versión verificada el 2026-11-18 |
|---|---|---|
| Lenguaje | Java LTS | 25 |
| Framework | Spring Boot | 4.1.2 |
| Límites entre módulos | Spring Modulith | 2.1.2 |
| Base de datos | PostgreSQL | 18.7 |
| Cambios de estructura | Flyway | La que administra Spring Boot 4.1.2 |

- Todo acceso se niega por defecto; cada ruta se abre a propósito.
- La auditoría se protege en la propia base de datos: no admite cambios ni borrados.
- La configuración sensible llega por variables de entorno.

## Consecuencias

- Una prueba falla si un módulo invade a otro.
- Spring Boot 4.1 tiene soporte hasta julio de 2027; hay que planificar el paso a 4.2 cuando sea estable.
- JPA, OpenAPI y Redis se agregan solo cuando un módulo los necesite.
