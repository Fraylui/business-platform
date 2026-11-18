# Business platform

Modular SaaS platform for small businesses in Peru. The brand name is configuration and never appears in code.

## Structure

| Path | Content |
|---|---|
| `apps/business` | Workspace for business owners and staff (Next.js) |
| `packages/design-tokens` | Colors, surfaces and type shared by every screen |
| `services/platform` | Modular monolith (Java 25, Spring Boot) |
| `infrastructure` | Local PostgreSQL with Docker Compose |
| `scripts` | Project commands |
| `docs` | Source documents, decisions and work cycles |

## Requirements

- Node.js 24 or later and pnpm 12
- JDK 25
- Docker, only to run the local database

## Commands

| Command | Purpose |
|---|---|
| `pnpm install` | Install web dependencies |
| `pnpm verify` | Run every test, type check and build |
| `pnpm verify:web` | Verify only the web apps |
| `pnpm verify:platform` | Verify only the server, with a real PostgreSQL 18 and no Docker |
| `pnpm dev:platform:local` | Start the server with a temporary PostgreSQL 18, without Docker |
| `pnpm dev:business` | Start the business app (needs the server running) |
| `pnpm database:up` | Start the local database (first copy `infrastructure/.env.example` to `infrastructure/.env`) |
| `pnpm dev:platform` | Start the server (requires `DATABASE_URL`, `DATABASE_USERNAME` and `DATABASE_PASSWORD`) |

## Working rules

- Every change follows the cycle in `docs/notes/rule-workflow.md`.
- Important choices are recorded in `docs/decisions`.
- Secrets never enter the repository.
