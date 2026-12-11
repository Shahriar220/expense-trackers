import { defineConfig } from 'vitest/config'

// Security rules tests. They need the Firestore emulator: run `npm run ci:rules`.
export default defineConfig({
  test: { include: ['tests/**/*.test.ts'], environment: 'node', testTimeout: 20000, fileParallelism: false },
})
