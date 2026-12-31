# Expense Tracker

Shared expense books for families, couples and groups, on Android and the web. Everyone in a book
sees new entries live. Free, with no ads.

**[Open the web app](https://expense-tracker-1f8fc.web.app)** ·
**[Download for Android](https://github.com/Shahriar220/expense-trackers/releases/tag/android-latest)** (APK, Android 8 or later) ·
**[Give feedback](https://github.com/Shahriar220/expense-trackers/issues/new)**

![Home, Insights, Balances and the Hisab assistant, with sample data](docs/images/screenshots.png)

## What it does

- **Shared books** for home, trips or groups, each with its own currency, budget and member roles
- **Splitting** between members and guests, with who owes whom and settle up
- **Budgets and insights** by month and category, plus recurring entries and CSV export
- **Quick entry** by typing or speaking, such as "lunch 12.50 card yesterday"; you check it before it's saved
- **Hisab**, an assistant that answers questions about your spending. It uses built-in rules, with an
  optional AI model that runs on your own device (a large download; on the web it needs Chrome or Edge
  on a computer with a suitable graphics card)
- **Six languages**: English, Bangla, Arabic, Hindi, Urdu and Spanish
- **Works offline** and syncs when you're back online

## Before you try it

This is an early project, and feedback is very welcome. Please know that:

- You need an account (Google or email). Entries are stored in the maintainer's Firebase project.
  Security rules limit each book to its members, but it isn't end-to-end encrypted, so the
  maintainer could technically access the data. Use made-up entries if you're only testing.
- There's no "delete account" button yet.
- Voice entry uses your browser's or phone's own speech service and doesn't work in Firefox.
- The translations haven't been checked by native speakers. Corrections are welcome in [`i18n/`](i18n/README.md).

To keep the data to yourself, run it with your own free Firebase project: see [SETUP.md](SETUP.md).

## For developers

| | Where | Docs |
|---|---|---|
| Android app | `app/` (Kotlin, Jetpack Compose) | [SETUP.md](SETUP.md) |
| Web app | `web/` (React, TypeScript, Vite) | [web/EMULATOR.md](web/EMULATOR.md) |
| Translations | `i18n/` (shared by both apps) | [i18n/README.md](i18n/README.md) |
| Security rules | `firestore.rules` (tests in `web/tests/`) | |
| Push notifications | `functions/` (optional Cloud Function) | [SETUP.md](SETUP.md#3-notifications) |
| CI/CD | `.github/workflows/` | [CI-CD.md](CI-CD.md) |

Both apps read and write the same Firestore documents, so a book edited on the phone updates in
the browser instantly, and the other way round. The web app's shared logic (`web/src/core/`) mirrors
`app/.../data/` and runs the same test cases.

To try the web app with fake data and no Firebase account, follow [web/EMULATOR.md](web/EMULATOR.md).

Bug reports, ideas and pull requests are welcome. For a larger change, please open an issue first.

## License

[MIT](LICENSE)
