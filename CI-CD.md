# CI/CD

Three GitHub Actions workflows run when the files they cover change:

| Workflow | On every pull request and push | On push to `main` |
|---|---|---|
| **Android** (`app/`) | Unit tests, lint, debug APK (downloadable from the run) | Signed release APK → the website's download link (and testers, if turned on in step 4) |
| **Web** (`web/`) | Lint, type-check, unit tests, production build; a 7-day **preview link** is posted on the pull request | Deploy to Firebase Hosting: https://expense-tracker-1f8fc.web.app |
| **Firestore rules** (`firestore.rules`) | 15 security-rule tests against the Firestore emulator | Publish the rules to Firebase |

Dependabot opens weekly pull requests for Gradle and npm updates, and monthly ones for the actions.

The pipeline skips any step whose secrets are missing and says so in the run, so you can set things up gradually.

## One-time setup

GitHub: **Settings → Secrets and variables → Actions**.

### 1. The Firebase web config (done)

The web app "Expense Tracker Web" is registered in Firebase, and its public config is in `.github/workflows/web.yml`. These values aren't secret: they ship in the built site, and the security rules protect the data.

To use another Firebase app, set repository **Variables** with the same names (`VITE_FIREBASE_API_KEY`, `VITE_FIREBASE_APP_ID`, `VITE_FIREBASE_MESSAGING_SENDER_ID`). They override the values in the workflow.

For local development, put the same values in `web/.env.local` (copy `web/.env.example`).

Google sign-in already works on the web: the `web.app` and `firebaseapp.com` domains are authorized by default. If you add a custom domain, add it under Authentication → Settings → Authorized domains.

### 2. A service account for deploys

Deploys use the service account `github-deploy@expense-tracker-1f8fc.iam.gserviceaccount.com`, with these roles:

- **Firebase Hosting Admin**
- **Firebase App Distribution Admin**
- **Firebase Rules Admin**
- **Cloud Datastore Index Admin**
- **API Keys Viewer**

To make or replace its key:

1. Google Cloud console → IAM → Service accounts → `github-deploy` → Keys → Add key → Create new key → JSON.
2. Paste the whole file into a repository secret named `FIREBASE_SERVICE_ACCOUNT`.
3. Delete the downloaded file, and any old key you replaced.

Don't use `npx firebase-tools init hosting:github` for this. It saves the secret under a different name (`FIREBASE_SERVICE_ACCOUNT_EXPENSE_TRACKER_1F8FC`), and its account can't publish rules or send Android builds to testers.

### 3. Android release signing

Make an upload keystore once, and **back it up somewhere safe**. Phones only accept an update signed with the same key, so if you lose it, everyone has to uninstall and reinstall.

```bash
keytool -genkeypair -keystore release.jks -alias expense -keyalg RSA -keysize 2048 -validity 10000
```

```bash
base64 -i release.jks | pbcopy
```

The second command copies the keystore as text. Add these secrets:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | the copied text |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | `expense` |
| `ANDROID_KEY_PASSWORD` | key password |

Never commit `release.jks`.

### 4. Testers (off for now)

The website's download link always has the newest build. To also send builds to testers through Firebase:

1. Firebase console → **App Distribution** → Get started → Testers & Groups. Create a group with the ID `family` and add your emails.
2. GitHub → Settings → Secrets and variables → Actions → **Variables**: add `APP_DISTRIBUTION_GROUPS` with the value `family` (or several groups: `family,friends`).

Testers install the **Firebase App Tester** app once; after that, each push to `main` shows up there as an update. Remove the variable to turn this off again.

**Note:** builds from the pipeline are signed with the new release key, not the debug key Android Studio uses. The first time, uninstall the Android Studio build before installing from App Tester. Data is safe: it lives in Firestore.

### 5. Approval before anything goes live (recommended)

GitHub → Settings → **Environments** → New environment `production` → tick **Required reviewers** and add yourself.

After that, deploys to Hosting, rule publishes and App Distribution releases wait for your click on the run page. Tests and previews still run on their own.

### 6. Web push (optional)

Firebase console → Project settings → Cloud Messaging → **Web Push certificates** → Generate key pair. Put the key in the repository variable `VITE_FIREBASE_VAPID_KEY`.

Push also needs the Cloud Function in `functions/` deployed (Blaze plan), the same as instant push on Android. Without it, the web app still shows notifications while it's open in a tab.

## Running things locally

```bash
cd web && npm install
```

```bash
npm run dev
```

`npm run dev` starts the web app against the real project (needs `web/.env.local`).

```bash
npm test
```

```bash
npm run ci:rules
```

`npm run ci:rules` runs the security-rule tests in a throwaway emulator, the same way CI does. It needs Java 21+.

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug
```

To try the web app with fake data and test accounts, see `web/EMULATOR.md`.
