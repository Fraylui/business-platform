# Business platform

Parent folder of the project. The frontend and the backend are independent projects.

| Folder | Content |
|---|---|
| `frontend/` | Web application (Next.js) |
| `backend/` | Server and database (Java, Spring Boot, PostgreSQL) |
| `docs/` | Source documents, decisions and work cycles |

Each project has its own README with its commands.

## Start locally

1. In `backend/`, run `.\\local.cmd`.
2. In `frontend/`, run `pnpm install`, then `pnpm dev`.
3. Open `http://localhost:3000`.

## Working rules

- Every change follows the cycle in `docs/notes/rule-workflow.md`.
- Important choices are recorded in `docs/decisions`.
- The brand name never appears in code, and secrets never enter the repository.
