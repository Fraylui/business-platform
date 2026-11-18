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

## API contract

`api/openapi.json` describes every endpoint, and the frontend generates its types from it. A test fails when the API changes without updating it:

```
.\maven.cmd test -Dtest=ApiContractTests -DupdateContract=true
```

## Adding a business category

Add one file to `src/main/resources/business-categories/`. No code changes are needed unless the category requires a new ability. See `docs/decisions/0006-business-categories-as-data.md`.

## Architecture

Modular monolith. Business modules follow the hexagonal architecture, and a test fails the build when a layer breaks these rules.

| Layer | Responsibility |
|---|---|
| `domain` | Business rules, free of frameworks and databases |
| `application` | Use cases and the ports they need |
| `adapter/in` | HTTP controllers |
| `adapter/out` | Database and external services |

## Modules

| Package | Responsibility |
|---|---|
| `identity` | People, sessions, passwords and account recovery |
| `tenancy` | One private database per business |
| `team` | Branches, roles, permissions and staff |
| `category` | Business categories and the abilities each business uses |
| `inventory` | Products, prices, lots, serial numbers and the stock ledger |
| `onboarding` | Business registration |
| `audit` | History that cannot be altered |
| `idempotency` | Operations that never run twice |
| `security` | Access rules, request limits and request tracing |
| `common` | Shared errors |

Database changes live in `src/main/resources/db`: `control` for the central database and `tenant` for each business.
