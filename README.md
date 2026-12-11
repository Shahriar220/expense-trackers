# Expense Tracker

Shared expense books for families and groups: budgets, insights, recurring entries, Splitwise-style
splitting and per-member roles. Everything syncs live through Firebase.

| | Where | Docs |
|---|---|---|
| Android app | `app/` (Kotlin, Jetpack Compose) | [SETUP.md](SETUP.md) |
| Web app | `web/` (React, TypeScript, Vite) | [web/EMULATOR.md](web/EMULATOR.md) |
| Security rules | `firestore.rules` (tests in `web/tests/`) | |
| Push notifications | `functions/` (optional Cloud Function) | [SETUP.md](SETUP.md#3-notifications) |
| CI/CD | `.github/workflows/` | [CI-CD.md](CI-CD.md) |

Both apps read and write the same Firestore documents, so a book edited on the phone updates in
the browser instantly, and the other way round. The web app's shared logic (`web/src/core/`) mirrors
`app/.../data/` and runs the same test cases.
