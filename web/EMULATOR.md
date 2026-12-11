# Local testing with the Firebase emulators

Runs the web app against local Auth and Firestore emulators that use the real `firestore.rules`.
Nothing touches the live project.

```bash
npx firebase emulators:start --only auth,firestore --project demo-expense   # from the repo root
npm run dev:emulator                                                         # from web/, opens http://localhost:5173
```

Emulator data is wiped when the emulators stop.

## Test accounts (emulator only)

| Who | Email | Password |
|---|---|---|
| Owner | owner@example.test | any password, 6+ characters |
| Second member | partner@example.test | any password, 6+ characters |
