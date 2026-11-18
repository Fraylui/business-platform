# 0003. PostgreSQL embebido para las pruebas

**Estado:** aceptada · 2026-11-18

## Contexto

El Anexo Tecnológico propone Testcontainers, que requiere Docker encendido. La laptop de desarrollo tiene 8 GB de RAM y Docker Desktop consume una parte importante.

## Decisión

Las pruebas del servidor usan `embedded-postgres`, que ejecuta un PostgreSQL 18.7 real sin Docker. Docker Compose queda para levantar la base de datos local cuando se ejecute el servidor.

## Consecuencias

- Las pruebas corren contra el mismo motor y versión mayor de producción.
- Las pruebas funcionan en cualquier equipo sin Docker.
- Si una prueba necesita servicios adicionales, se reevaluará Testcontainers.
