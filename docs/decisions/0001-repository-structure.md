# 0001. Un solo repositorio para todo el proyecto

**Estado:** aceptada · 2026-11-18

## Contexto

La plataforma tendrá aplicación de negocios, panel interno, web pública y servidor. Deben compartir diseño y evolucionar juntos, con un equipo pequeño.

## Decisión

Usar un monorepo con pnpm y Turborepo: `apps/` para pantallas, `packages/` para piezas compartidas y `services/` para el servidor. Cada aplicación se crea cuando le toca su loop.

## Consecuencias

- Un cambio de diseño llega a todas las pantallas desde `packages/design-tokens`.
- Un solo comando verifica todo el proyecto.
- Java queda fuera de pnpm; `scripts/maven.mjs` lo integra a los mismos comandos.
