# 0001. Carpeta padre con frontend y backend

**Estado:** aceptada · 2026-11-18 · decidido por el usuario

## Contexto

`business-platform` es solo la carpeta padre. Dentro deben vivir los proyectos, separados e independientes.

## Decisión

| Carpeta | Contenido |
|---|---|
| `frontend/` | Proyecto web con sus propias dependencias y comandos |
| `backend/` | Proyecto del servidor con sus propias dependencias y comandos |
| `docs/` | Documentos, decisiones y ciclos de trabajo |

La carpeta padre no tiene código ni dependencias. Un solo repositorio git guarda el historial de ambos proyectos.

## Consecuencias

- Cada proyecto se instala, prueba y ejecuta por separado.
- El diseño compartido vive en `frontend/src/styles`.
- La base de datos local se levanta desde `backend/compose.yaml`.
