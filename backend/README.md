# Backend

Modular monolith that serves the platform (Java 25, Spring Boot, PostgreSQL 18).

## Commands

Run them inside this folder.

| Command | Purpose |
|---|---|
| `.\\maven.cmd verify` | Run every test against a real PostgreSQL 18, without Docker |
| `.\\local.cmd` | Start on port 8080 with a temporary database; emails are printed in the console |
| `docker compose up -d` | Start the local PostgreSQL (first copy `.env.example` to `.env`) |
| `.\\maven.cmd spring-boot:run` | Start against the configured database |

## Modules

| Package | Responsibility |
|---|---|
| `identity` | People, sessions, passwords and account recovery |
| `tenancy` | One private database per business |
| `team` | Branches, roles, permissions and staff |
| `onboarding` | Business registration |
| `audit` | History that cannot be altered |
| `security` | Access rules for every route |
| `common` | Shared errors |

Database changes live in `src/main/resources/db`: `control` for the central database and `tenant` for each business.
