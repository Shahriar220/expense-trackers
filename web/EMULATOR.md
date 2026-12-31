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

## The assistant (Hisab)

Works with the emulators. The built-in rules answer without any setup. The optional model (Gemma 4 E2B, 2.3 GB)
needs Chrome or Edge on a computer with WebGPU; it is downloaded from Hugging Face and its runtime from jsDelivr,
then runs in the browser. There is no API key and nothing to pay for.
