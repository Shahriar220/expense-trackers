import {
  GoogleAuthProvider, createUserWithEmailAndPassword, sendPasswordResetEmail, signInWithEmailAndPassword,
  signInWithPopup, signOut as fbSignOut, updateProfile,
} from 'firebase/auth'
import { fbAuth } from './firebase'
import { saveUserDoc } from './repo'
import { disablePush } from './push'

export async function signInWithEmail(email: string, password: string) {
  const { user } = await signInWithEmailAndPassword(fbAuth(), email.trim(), password)
  await saveUserDoc(user)
}

export async function signUpWithEmail(name: string, email: string, password: string) {
  const { user } = await createUserWithEmailAndPassword(fbAuth(), email.trim(), password)
  await updateProfile(user, { displayName: name.trim() })
  await saveUserDoc(user, name.trim())
}

export async function signInWithGoogle() {
  const { user } = await signInWithPopup(fbAuth(), new GoogleAuthProvider())
  await saveUserDoc(user)
}

export const sendPasswordReset = (email: string) => sendPasswordResetEmail(fbAuth(), email.trim())

export async function updateDisplayName(name: string) {
  const user = fbAuth().currentUser
  if (!user) return
  await updateProfile(user, { displayName: name.trim() })
  await saveUserDoc(user, name.trim())
}

export async function signOut() {
  await disablePush().catch(() => undefined)
  await fbSignOut(fbAuth())
}

/** Turns Firebase error codes into sentences people understand. */
export function friendlyAuthError(e: unknown): string {
  const code = (e as { code?: string })?.code ?? ''
  const map: Record<string, string> = {
    'auth/invalid-credential': 'Wrong email or password.',
    'auth/invalid-email': "That email address doesn't look right.",
    'auth/user-not-found': 'No account with that email. Create one instead?',
    'auth/wrong-password': 'Wrong email or password.',
    'auth/email-already-in-use': 'That email already has an account. Sign in instead.',
    'auth/weak-password': 'Use at least 6 characters for the password.',
    'auth/too-many-requests': 'Too many attempts. Wait a minute and try again.',
    'auth/network-request-failed': 'No internet connection.',
    'auth/popup-closed-by-user': 'Google sign-in was closed before finishing.',
    'auth/popup-blocked': 'Your browser blocked the Google sign-in window. Allow pop-ups for this site.',
    'auth/unauthorized-domain': 'This website address is not allowed to sign in yet (add it in Firebase → Authentication → Settings → Authorized domains).',
    'auth/operation-not-allowed': 'This sign-in method is turned off in Firebase Authentication.',
  }
  return map[code] ?? (e instanceof Error ? e.message : 'Something went wrong.')
}
