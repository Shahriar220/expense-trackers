import {
  GoogleAuthProvider, createUserWithEmailAndPassword, sendEmailVerification, sendPasswordResetEmail, signInWithEmailAndPassword,
  signInWithPopup, signOut as fbSignOut, updateProfile, type User,
} from 'firebase/auth'
import { fbAuth } from './firebase'
import { saveUserDoc } from './repo'
import { disablePush } from './push'
import { language, t } from '../core/i18n'

export async function signInWithEmail(email: string, password: string) {
  const { user } = await signInWithEmailAndPassword(fbAuth(), email.trim(), password)
  await saveUserDoc(user)
}

export async function signUpWithEmail(name: string, email: string, password: string) {
  const { user } = await createUserWithEmailAndPassword(fbAuth(), email.trim(), password)
  await updateProfile(user, { displayName: name.trim() })
  await saveUserDoc(user, name.trim())
  await sendConfirmation(user).catch(() => undefined) // they can send it again from the app
}

/** Emails a link that proves the address is theirs. Email invites need it (see firestore.rules). */
export const sendConfirmation = (user: User) => {
  fbAuth().languageCode = language()
  return sendEmailVerification(user)
}

/** Whether the address is confirmed, with a sign-in token that says so, which the rules read. */
export async function emailConfirmed(user: User): Promise<boolean> {
  if (!user.emailVerified) await user.reload().catch(() => undefined)
  if (!user.emailVerified) return false
  const claims = (await user.getIdTokenResult().catch(() => null))?.claims
  if (claims && claims.email_verified !== true) await user.getIdToken(true).catch(() => undefined)
  return true
}

export async function signInWithGoogle() {
  const { user } = await signInWithPopup(fbAuth(), new GoogleAuthProvider())
  await saveUserDoc(user)
}

export const sendPasswordReset = (email: string) => {
  fbAuth().languageCode = language()
  return sendPasswordResetEmail(fbAuth(), email.trim())
}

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
    'auth/invalid-credential': t('Wrong email or password.'),
    'auth/invalid-email': t("That email address doesn't look right."),
    'auth/user-not-found': t('No account with that email. Create one instead?'),
    'auth/wrong-password': t('Wrong email or password.'),
    'auth/email-already-in-use': t('That email already has an account. Sign in instead.'),
    'auth/weak-password': t('Use at least 6 characters for the password.'),
    'auth/too-many-requests': t('Too many attempts. Wait a minute and try again.'),
    'auth/network-request-failed': t('No internet connection.'),
    'auth/popup-closed-by-user': t('Google sign-in was closed before finishing.'),
    'auth/popup-blocked': t('Your browser blocked the Google sign-in window. Allow pop-ups for this site.'),
    'auth/unauthorized-domain': t('This website address is not allowed to sign in yet (add it in Firebase → Authentication → Settings → Authorized domains).'),
    'auth/operation-not-allowed': t('This sign-in method is turned off in Firebase Authentication.'),
  }
  return map[code] ?? (e instanceof Error ? e.message : t('Something went wrong.'))
}
