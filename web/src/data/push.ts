// Browser notifications. Two kinds:
//  - local: shown by this tab while it's open (new entries from others, budget alerts), no setup;
//  - web push: FCM delivers even when the site is closed. Needs VITE_FIREBASE_VAPID_KEY and the
//    Cloud Function in /functions (it already sends to every token in users/{uid}.fcmTokens).
import { deleteToken, getMessaging, getToken, isSupported } from 'firebase/messaging'
import { fbAuth, firebaseApp, useEmulator, vapidKey } from './firebase'
import { addPushToken, removePushToken } from './repo'
import { t } from '../core/i18n'

export const notificationsSupported = () => typeof Notification !== 'undefined'
export const pushConfigured = () => Boolean(vapidKey) && !useEmulator

export async function askPermission(): Promise<boolean> {
  if (!notificationsSupported()) return false
  if (Notification.permission === 'granted') return true
  if (Notification.permission === 'denied') return false
  return (await Notification.requestPermission()) === 'granted'
}

export function showLocal(title: string, body: string, tag?: string) {
  if (!notificationsSupported() || Notification.permission !== 'granted') return
  // Only when the tab isn't in front; otherwise the in-app message is enough.
  if (document.visibilityState === 'visible') return
  new Notification(title, { body, tag, icon: '/logo.svg', badge: '/logo.svg' })
}

async function registration() {
  return navigator.serviceWorker.register('/firebase-messaging-sw.js')
}

/** Registers this browser for push. Returns an error sentence, or null when it worked. */
export async function enablePush(): Promise<string | null> {
  if (!pushConfigured()) return t('Web push is not set up yet (needs the Web Push key in the site settings).')
  if (!(await isSupported())) return t("This browser doesn't support web push.")
  if (!(await askPermission())) return t('Notifications are blocked for this site. Allow them in the browser settings.')
  const uid = fbAuth().currentUser?.uid
  if (!uid) return t('Sign in first.')
  const token = await getToken(getMessaging(firebaseApp()), { vapidKey, serviceWorkerRegistration: await registration() })
  await addPushToken(uid, token)
  localStorage.setItem('expense-tracker.pushToken', token)
  return null
}

export async function disablePush() {
  const token = localStorage.getItem('expense-tracker.pushToken')
  const uid = fbAuth().currentUser?.uid
  if (!token) return
  localStorage.removeItem('expense-tracker.pushToken')
  if (uid) await removePushToken(uid, token).catch(() => undefined)
  if (await isSupported()) await deleteToken(getMessaging(firebaseApp())).catch(() => undefined)
}
