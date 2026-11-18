# Business app

Workspace used by business owners and their staff. The sales screen still works with sample data; it connects to the platform service in later loops.

| Command (from the repository root) | Purpose |
|---|---|
| `pnpm dev:business` | Start the app in development mode |
| `pnpm verify:web` | Run tests, type checks and the production build |

| Path | Content |
|---|---|
| `src/domain/` | Sale rules: money, stock, payments and search |
| `src/data/` | Sample businesses |
| `src/state/` | Current sale, device storage and test results |
| `src/components/` | Screens and panels |
