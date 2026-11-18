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
- Every version is tagged in git and described in `CHANGELOG.md`.
- The brand name never appears in code, and secrets never enter the repository.

## Quality checks

`quality.cmd` runs every automatic check and stops at the first failure:

| Check | What it protects |
|---|---|
| Backend tests and architecture rules | Business rules and module boundaries |
| Coverage of at least 90% of lines and 75% of branches | Code that nobody tests |
| SpotBugs | Serious defects found without running the code |
| API contract | Frontend and backend staying in sync |
| ESLint and TypeScript | Frontend mistakes |
| `pnpm audit` | Frontend libraries with known vulnerabilities |

Browser journeys need both servers running: `pnpm test:journeys` from `frontend/`.
