# CI/CD

Three GitHub Actions workflows run when the files they cover change:

| Workflow | On every pull request and push | On push to `main` |
|---|---|---|
| **Android** (`app/`) | Unit tests, lint, debug APK (downloadable from the run) | Signed release APK → testers via Firebase App Distribution |
| **Web** (`web/`) | Lint, type-check, unit tests, production build; a 7-day **preview link** is posted on the pull request | Deploy to Firebase Hosting: https://expense-tracker-1f8fc.web.app |
| **Firestore rules** (`firestore.rules`) | 15 security-rule tests against the Firestore emulator | Publish the rules to Firebase |

Dependabot opens weekly pull requests for Gradle and npm updates, and monthly ones for the actions.

The pipeline skips any step whose secrets are missing and says so in the run, so you can set things up gradually.

## One-time setup

GitHub: **Settings → Secrets and variables → Actions**.

### 1. Register the web app in Firebase

1. Firebase console → Project settings → **Your apps** → **Add app** → Web (`</>`). Name it "Expense Tracker Web". You don't need to tick Hosting here.
2. Copy the values from the `firebaseConfig` it shows into repository **Variables** (not secrets; they aren't secret):

   | Variable | From `firebaseConfig` |
   |---|---|
   | `VITE_FIREBASE_API_KEY` | `apiKey` |
   | `VITE_FIREBASE_APP_ID` | `appId` |
   | `VITE_FIREBASE_MESSAGING_SENDER_ID` | `messagingSenderId` |

3. For local development, put the same values in `web/.env.local` (copy `web/.env.example`).

Google sign-in already works on the web: the `web.app` and `firebaseapp.com` domains are authorized by default. If you add a custom domain, add it under Authentication → Settings → Authorized domains.

### 2. A service account for deploys

The easiest way: run this once from the repository folder. It creates the account and the `FIREBASE_SERVICE_ACCOUNT` secret for you.

```bash
npx firebase-tools init hosting:github
```

Or create it by hand: Google Cloud console → IAM → Service accounts → Create, with these roles:

- **Firebase Hosting Admin**
- **Firebase App Distribution Admin**
- **Firebase Rules Admin**
- **Cloud Datastore Index Admin**
- **API Keys Viewer**

Then go to Keys → Add key → JSON, and paste the whole file into a secret named `FIREBASE_SERVICE_ACCOUNT`.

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

### 4. Testers

Firebase console → **App Distribution** → Get started → Testers & Groups. Create a group with the ID `family` and add your emails. Testers install the **Firebase App Tester** app once; after that, each push to `main` shows up there as an update.

To use other groups, set a repository variable `APP_DISTRIBUTION_GROUPS`, for example `family,friends`.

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
