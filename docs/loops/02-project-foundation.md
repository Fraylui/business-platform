# Loop 2: base del proyecto

## Objetivo

Dejar una base ordenada, segura y verificable sobre la que se construyen todos los módulos.

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Repositorio git local | `git log` muestra el historial |
| Estructura definitiva | `frontend`, `backend`, `docs` |
| Pantalla de venta intacta | Pruebas y recorridos en navegador aprobados |
| Diseño compartido | Los colores viven en `frontend/src/styles` |
| Servidor con PostgreSQL 18 | Las pruebas corren sobre PostgreSQL 18.7 real |
| Acceso negado por defecto | Las rutas desconocidas responden 401 |
| Auditoría que no se altera | Modificar o borrar un evento falla en la base de datos |
| Módulos separados | Spring Modulith verifica sus límites |
| Un solo comando | `.\maven.cmd verify` en `backend/` y `pnpm verify` en `frontend/` |
| Sin secretos ni marca en el código | Revisión antes de cada commit |

## Pendiente fuera de este loop

- Levantar PostgreSQL con Docker Compose en la laptop.
- Integración continua, cuando exista un repositorio remoto autorizado.
- Inicio de sesión, negocios y permisos: Loop 3.
