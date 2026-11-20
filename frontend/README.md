# Frontend

Web application used by business owners and their staff (Next.js, React, TypeScript and Tailwind CSS). The sales screen still works with sample data; it connects to the backend in later loops.

## Commands

Run them inside this folder.

| Command | Purpose |
|---|---|
| `pnpm install` | Install dependencies |
| `pnpm dev` | Start in development mode |
| `pnpm verify` | Check the API contract, then run tests, the production build and type checks |
| `pnpm contract:generate` | Regenerate the API types from `backend/api/openapi.json` |
| `pnpm start` | Serve the production build on port 4173 |
| `pnpm test:journeys` | Run full journeys in Chrome (needs `pnpm start`, the backend and `BACKEND_LOG`) |
| `node e2e/speed.mjs` | Measure how fast the main screens appear on a modest phone (4x slower processor, slow 4G); the goal is 2.5 s |

The backend must be running on port 8080. Set `PLATFORM_URL` to use another address.

Set `NEXT_PUBLIC_PLATFORM_NAME` at build time to show the commercial name beside the mark on the sign-in screens. The name never lives in the code.

## Structure

| Path | Content |
|---|---|
| `src/app/` | Routes |
| `src/components/` | Screens and panels |
| `src/domain/` | Sale rules: money, stock, payments and search |
| `src/data/` | Sample businesses |
| `src/lib/` | Backend client and types generated from the API contract |
| `src/state/` | Current sale and device storage |
| `src/styles/` | Design tokens |
