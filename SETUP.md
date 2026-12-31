# Expense Tracker — setup

An Android app (Kotlin + Jetpack Compose + Firebase) for tracking expenses in **shared books**.
You and your wife (or anyone) join the same book and every transaction syncs live to all phones,
offline included.

## 1. Create the Firebase project (≈10 minutes, free plan)

1. Go to <https://console.firebase.google.com> → **Add project** (Google Analytics is optional).
2. **Add app → Android**
   - Package name: `com.example.expensecalculator`
   - Debug SHA-1 (this Mac's debug key):
     `D2:72:3F:BC:0D:12:1B:22:2D:8F:2C:7C:38:AE:B1:F3:97:B8:AE:A3`
   - Also add the SHA-256 under Project settings → Your apps → Add fingerprint:
     `BA:4B:5B:B6:5B:1B:FD:0B:8C:07:77:94:5F:3E:22:30:05:C6:90:E3:30:EF:CA:4E:1F:DD:E2:52:2C:7B:4B:E2`
   - Download **google-services.json** and put it in `app/` (next to `app/build.gradle.kts`).
3. **Build → Authentication → Get started**, enable **Email/Password** and **Google**.
   After enabling Google, **download google-services.json again** (it now contains the web
   client id that Google sign-in needs) and replace the file in `app/`.
4. **Build → Firestore Database → Create database** (production mode, any region close to you,
   e.g. `asia-south1`).
5. **Firestore → Rules**: paste the contents of [`firestore.rules`](firestore.rules) and **Publish**.
   (Or with the Firebase CLI: `firebase deploy --only firestore:rules`.)

Rebuild and run from Android Studio. Without `google-services.json` the app still builds but shows
a setup screen.

> Release builds: when you sign a release APK/AAB, add that key's SHA-1/SHA-256 in Firebase too,
> otherwise Google sign-in fails on the release build.

## 2. Share with your wife

1. Sign in, create a book (e.g. “🏠 Home”, currency BDT).
2. Home → tap the person icon (or More → Share & members).
3. Either tap **Share** to send the 6-character invite code over WhatsApp/Messenger/Gmail, or type her
   email under **Invite by email** — she'll see the invite once she signs in with that address. If she signed up with a password,
   she first confirms the address with the link the app emails her. The code needs no confirmation.
4. She installs the app, signs in, and taps **Join**. From then on you both see and edit the same book.

## 3. Notifications

| What | How it works | Needs a server? |
|---|---|---|
| Partner added a transaction | Background check every ~15 min + in-app banner when open | No |
| Budget at 80% / 100% | Checked on every change and in the background | No |
| Recurring bill auto-added | Background worker posts due rules (rent, salary…) | No |
| Daily reminder | At the time you pick, only if you logged nothing today | No |
| **Instant** push when partner spends | Cloud Function in `functions/` | Yes — Blaze (pay-as-you-go) plan, free tier covers a family easily |

To turn on instant push:

```bash
npm install -g firebase-tools
firebase login
firebase use --add            # pick your project
cd functions && npm install && cd ..
firebase deploy --only functions,firestore:rules
```

Then in the app: **More → Instant push (Cloud Functions)** → on (this stops the 15-minute check
from sending duplicates).

## Features

- Google and email sign-in, password reset
- Multiple books (personal, family, trip…), each with its own currency, members and budget
- Invite by code or email, member list, remove member, leave/delete book
- Expenses and income with category, date, payment method, “paid by”, notes
- Amount field doubles as a calculator (`120+35×2`)
- Recurring transactions (daily/weekly/monthly/yearly), duplicate-safe across devices
- Monthly and per-category budgets with progress bars and alerts
- Dashboard: balance, income/spent, daily spending chart, projection, top categories
- Insights: category donut, 6-month income vs expense, who paid / settle-up for equal split,
  payment-method breakdown, savings rate
- Search and filter by type, category and member; undo on delete
- Custom categories (icon + color), shared with the book
- CSV export (month or all) via the share sheet → Gmail, Drive, Sheets
- Light/dark/system theme, optional wallpaper colors
- Works offline; syncs when back online

## Project layout

```
app/src/main/java/com/example/expensecalculator/
  ExpenseApp.kt            app + dependency container
  MainActivity.kt          theme, auth gate, notification permission, deep links
  data/                    models, Firestore repositories, settings, analytics
  notifications/           channels, budget alerts, background workers, FCM service
  ui/                      Compose screens (home, transactions, edit, stats, books, budget,
                           recurring, categories, settings) + shared components/charts
  util/                    money/date formatting, CSV export
firestore.rules            security rules (members-only access, safe join/leave)
functions/                 optional Cloud Function for instant push
```

Firestore data model:

```
users/{uid}                         name, email, fcmTokens[]
books/{bookId}                      name, emoji, currency, ownerId, memberIds[], members{uid:{name,email}},
                                    invitedEmails[], inviteCode, monthlyBudget, categoryBudgets{}, customCategories[]
books/{bookId}/transactions/{id}    type, amount, title, categoryId, date, paidBy, createdBy, paymentMethod, note
books/{bookId}/recurring/{id}       title, amount, type, categoryId, frequency, nextDate, active
inviteCodes/{CODE}                  bookId
```
