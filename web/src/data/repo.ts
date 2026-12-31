// Firestore reads and writes. Field names and shapes match the Android repositories exactly,
// because the same security rules check both apps.
import type { User } from 'firebase/auth'
import {
  FieldPath, Timestamp, arrayRemove, arrayUnion, collection, deleteDoc, deleteField, doc, getDoc, getDocs, limit,
  onSnapshot, orderBy, query, runTransaction, serverTimestamp, setDoc, updateDoc, where, writeBatch,
  type DocumentData, type Unsubscribe,
} from 'firebase/firestore'
import { dateOf, firstDay, addMonths, todayIso } from '../core/dates'
import {
  inviteAccess, nextDate, parseBook, parseRule, parseTransaction, sortTxs,
  type Book, type RecurringRule, type Transaction,
} from '../core/models'
import { DEFAULT_ACCESS, accessToMap, emailKey, type Access } from '../core/roles'
import { categoryToMap, type Category } from '../core/categories'
import { parseTask, type TaskStatus, type WorkTask } from '../core/tasks'
import { fbDb } from './firebase'
import { t } from '../core/i18n'

const db = fbDb
const books = () => collection(db(), 'books')
const codes = () => collection(db(), 'inviteCodes')
const txs = (bookId: string) => collection(db(), 'books', bookId, 'transactions')
const rules = (bookId: string) => collection(db(), 'books', bookId, 'recurring')
const tasks = (bookId: string) => collection(db(), 'books', bookId, 'tasks')

export const toTimestamp = (iso: string) => Timestamp.fromDate(dateOf(iso))

export const displayName = (u: User) => u.displayName?.trim() || u.email?.split('@')[0] || 'Me'

const memberMap = (u: User) => ({
  name: displayName(u),
  email: (u.email ?? '').toLowerCase(),
  photoUrl: u.photoURL ?? null,
})

function newCode(): string {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'
  const bytes = crypto.getRandomValues(new Uint32Array(6))
  return Array.from(bytes, (b) => alphabet[b % alphabet.length]).join('')
}

/**
 * A snapshot listener that resubscribes after an error, with backoff. Needed because a book
 * created on this device shows up from the local cache before the server has it, and the
 * server rejects listeners on its transactions until then (rules check membership).
 */
function resilient(subscribe: (onError: (e: Error) => void, onOk: () => void) => Unsubscribe, onGiveUp: () => void): Unsubscribe {
  let unsub: Unsubscribe | null = null
  let timer: ReturnType<typeof setTimeout> | undefined
  let tries = 0
  let stopped = false
  const start = () => {
    unsub = subscribe(() => {
      unsub?.()
      if (stopped) return
      if (++tries > 6) { onGiveUp(); return }
      timer = setTimeout(start, Math.min(500 * 2 ** tries, 15000))
    }, () => { tries = 0 })
  }
  start()
  return () => { stopped = true; clearTimeout(timer); unsub?.() }
}

// ------------------------------------------------------------------ Books

export function observeMyBooks(uid: string, cb: (b: Book[]) => void, onError: (e: Error) => void): Unsubscribe {
  return onSnapshot(query(books(), where('memberIds', 'array-contains', uid)), (snap) => {
    cb(snap.docs.map((d) => parseBook(d.id, d.data())).sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase())))
  }, onError)
}

export function observeInvites(email: string, cb: (b: Book[]) => void): Unsubscribe {
  return resilient((onError, onOk) => onSnapshot(query(books(), where('invitedEmails', 'array-contains', email.toLowerCase())),
    (snap) => { onOk(); cb(snap.docs.map((d) => parseBook(d.id, d.data()))) }, onError), () => cb([]))
}

export async function createBook(u: User, name: string, emoji: string, currency: string, splitMode: boolean): Promise<string> {
  const ref = doc(books())
  const code = newCode()
  const batch = writeBatch(db())
  batch.set(ref, {
    name: name.trim(), emoji, currency, ownerId: u.uid, memberIds: [u.uid], members: { [u.uid]: memberMap(u) },
    invitedEmails: [], inviteCode: code, monthlyBudget: 0, categoryBudgets: {}, customCategories: [],
    splitMode, roles: {}, inviteRoles: {}, codeAccess: accessToMap(DEFAULT_ACCESS), guests: {},
    createdAt: serverTimestamp(),
  })
  batch.set(doc(codes(), code), { bookId: ref.id, createdBy: u.uid, access: accessToMap(DEFAULT_ACCESS) })
  await batch.commit()
  return ref.id
}

export const updateBook = (bookId: string, fields: DocumentData) => updateDoc(doc(books(), bookId), fields)

export const setCategoryBudget = (bookId: string, categoryId: string, amount: number | null) =>
  updateDoc(doc(books(), bookId), new FieldPath('categoryBudgets', categoryId), amount && amount > 0 ? amount : deleteField())

export const saveCustomCategories = (bookId: string, list: Category[]) =>
  updateDoc(doc(books(), bookId), { customCategories: list.map(categoryToMap) })

export const inviteEmail = (bookId: string, email: string, access: Access) => {
  const e = email.trim().toLowerCase()
  return updateDoc(doc(books(), bookId), new FieldPath('inviteRoles', emailKey(e)), accessToMap(access), 'invitedEmails', arrayUnion(e))
}

export const setInviteAccess = (bookId: string, email: string, access: Access) =>
  updateDoc(doc(books(), bookId), new FieldPath('inviteRoles', emailKey(email)), accessToMap(access))

export const cancelInvite = (bookId: string, email: string) =>
  updateDoc(doc(books(), bookId), 'invitedEmails', arrayRemove(email), new FieldPath('inviteRoles', emailKey(email)), deleteField())

export async function regenerateCode(book: Book) {
  const code = newCode()
  const batch = writeBatch(db())
  batch.set(doc(codes(), code), { bookId: book.id, createdBy: book.ownerId, access: accessToMap(book.codeAccess) })
  batch.update(doc(books(), book.id), { inviteCode: code })
  if (book.inviteCode) batch.delete(doc(codes(), book.inviteCode))
  await batch.commit()
}

export async function setCodeAccess(book: Book, access: Access) {
  const batch = writeBatch(db())
  batch.update(doc(books(), book.id), { codeAccess: accessToMap(access) })
  if (book.inviteCode) batch.set(doc(codes(), book.inviteCode), { bookId: book.id, access: accessToMap(access) }, { merge: true })
  await batch.commit()
}

export const setMemberAccess = (bookId: string, uid: string, access: Access) =>
  updateDoc(doc(books(), bookId), new FieldPath('roles', uid), accessToMap(access))

/** Joins with a 6-character code. The role comes from the code; rules check it matches. */
export async function joinWithCode(u: User, raw: string): Promise<string> {
  const code = raw.trim().toUpperCase()
  const snap = await getDoc(doc(codes(), code))
  const bookId = snap.get('bookId') as string | undefined
  if (!bookId) throw new Error(t("That invite code doesn't exist. Check it and try again."))
  const access = (snap.get('access') as DocumentData | undefined) ?? accessToMap(DEFAULT_ACCESS)
  await updateDoc(doc(books(), bookId),
    'memberIds', arrayUnion(u.uid),
    new FieldPath('members', u.uid), memberMap(u),
    new FieldPath('roles', u.uid), access,
    'lastJoin', { uid: u.uid, code },
  )
  return bookId
}

export const acceptInvite = (u: User, book: Book) =>
  updateDoc(doc(books(), book.id),
    'memberIds', arrayUnion(u.uid),
    new FieldPath('members', u.uid), memberMap(u),
    new FieldPath('roles', u.uid), accessToMap(inviteAccess(book, u.email ?? '')),
    'invitedEmails', arrayRemove((u.email ?? '').toLowerCase()),
  )

export const declineInvite = (u: User, bookId: string) =>
  updateDoc(doc(books(), bookId), 'invitedEmails', arrayRemove((u.email ?? '').toLowerCase()))

export const removeMember = (bookId: string, uid: string) =>
  updateDoc(doc(books(), bookId),
    'memberIds', arrayRemove(uid), new FieldPath('members', uid), deleteField(), new FieldPath('roles', uid), deleteField())

/** Updates your own name in every book you're in. */
export async function renameEverywhere(u: User, name: string, bookIds: string[]) {
  await Promise.all(bookIds.map((id) => updateDoc(doc(books(), id), new FieldPath('members', u.uid, 'name'), name)))
}

/** Owner only: deletes the book, its transactions, recurring rules, tasks and invite code. */
export async function deleteBook(book: Book) {
  const ref = doc(books(), book.id)
  for (const sub of ['transactions', 'recurring', 'tasks']) {
    for (;;) {
      const page = await getDocs(query(collection(ref, sub), limit(400)))
      if (page.empty) break
      const batch = writeBatch(db())
      page.docs.forEach((d) => batch.delete(d.ref))
      await batch.commit()
    }
  }
  const batch = writeBatch(db())
  if (book.inviteCode) batch.delete(doc(codes(), book.inviteCode))
  batch.delete(ref)
  await batch.commit()
}

// ------------------------------------------------------------------ Transactions

const parseAll = (docs: { id: string; data(): DocumentData }[]) => sortTxs(docs.map((d) => parseTransaction(d.id, d.data())))

/** Live transactions dated in [fromMonth, toMonth] inclusive. */
export function observeMonths(bookId: string, fromMonth: string, toMonth: string, cb: (t: Transaction[]) => void): Unsubscribe {
  return resilient((onError, onOk) => onSnapshot(query(txs(bookId),
    where('date', '>=', toTimestamp(firstDay(fromMonth))),
    where('date', '<', toTimestamp(firstDay(addMonths(toMonth, 1)))),
    orderBy('date', 'desc')), (snap) => { onOk(); cb(parseAll(snap.docs)) }, onError), () => cb([]))
}

export function observeAll(bookId: string, cb: (t: Transaction[]) => void): Unsubscribe {
  return resilient((onError, onOk) => onSnapshot(txs(bookId), (snap) => { onOk(); cb(parseAll(snap.docs)) }, onError), () => cb([]))
}

export async function getAll(bookId: string): Promise<Transaction[]> {
  return parseAll((await getDocs(query(txs(bookId), orderBy('date', 'desc')))).docs)
}

const txMap = (t: Transaction) => ({
  splitType: t.splitType, splits: t.splits, type: t.type, amount: t.amount, title: t.title,
  categoryId: t.categoryId, note: t.note, paymentMethod: t.paymentMethod, date: toTimestamp(t.date),
  paidBy: t.paidBy, createdBy: t.createdBy, createdByName: t.createdByName, recurringId: t.recurringId,
})

/** Saves without waiting for the server, so it works offline. Returns the id. */
export function saveTx(bookId: string, t: Transaction, editorUid: string): string {
  const data = { ...txMap(t), updatedAt: serverTimestamp(), updatedBy: editorUid }
  if (!t.id) {
    const ref = doc(txs(bookId))
    void setDoc(ref, { ...data, createdAt: serverTimestamp() })
    return ref.id
  }
  void updateDoc(doc(txs(bookId), t.id), data)
  return t.id
}

export function deleteTx(bookId: string, txId: string) {
  void deleteDoc(doc(txs(bookId), txId))
}

export function restoreTx(bookId: string, t: Transaction) {
  void setDoc(doc(txs(bookId), t.id), {
    ...txMap(t), createdAt: Timestamp.fromMillis(t.createdAtMillis), updatedAt: serverTimestamp(),
  })
}

// ------------------------------------------------------------------ Tasks

/** Every task in the book, live. Lists are small, so filtering happens in the browser. */
export function observeTasks(bookId: string, cb: (t: WorkTask[]) => void): Unsubscribe {
  return resilient((onError, onOk) => onSnapshot(tasks(bookId), (snap) => {
    onOk()
    cb(snap.docs.map((d) => parseTask(d.id, d.data())))
  }, onError), () => cb([]))
}

const taskMap = (t: WorkTask) => ({
  title: t.title, notes: t.notes, status: t.status, priority: t.priority,
  dueDate: t.dueDate ? toTimestamp(t.dueDate) : null, assignee: t.assignee,
  createdBy: t.createdBy, createdByName: t.createdByName,
  completedAt: t.completedAt ? toTimestamp(t.completedAt) : null, minutesSpent: t.minutesSpent,
})

/** Saves without waiting for the server, so it works offline. Returns the id. */
export function saveTask(bookId: string, t: WorkTask, editorUid: string): string {
  const data = { ...taskMap(t), updatedAt: serverTimestamp(), updatedBy: editorUid }
  if (!t.id) {
    const ref = doc(tasks(bookId))
    void setDoc(ref, { ...data, createdAt: serverTimestamp() })
    return ref.id
  }
  void updateDoc(doc(tasks(bookId), t.id), data)
  return t.id
}

/** Only the status fields, so an assignee with a view-only role may tick off their own task. */
export function setTaskStatus(bookId: string, taskId: string, status: TaskStatus, completedAt: string | null, editorUid: string) {
  void updateDoc(doc(tasks(bookId), taskId), {
    status, completedAt: completedAt ? toTimestamp(completedAt) : null, updatedAt: serverTimestamp(), updatedBy: editorUid,
  })
}

export function deleteTask(bookId: string, taskId: string) {
  void deleteDoc(doc(tasks(bookId), taskId))
}

export function restoreTask(bookId: string, t: WorkTask) {
  void setDoc(doc(tasks(bookId), t.id), {
    ...taskMap(t), createdAt: Timestamp.fromMillis(t.createdAtMillis), updatedAt: serverTimestamp(),
  })
}

// ------------------------------------------------------------------ Recurring

export function observeRules(bookId: string, cb: (r: RecurringRule[]) => void): Unsubscribe {
  return resilient((onError, onOk) => onSnapshot(rules(bookId), (snap) => {
    onOk()
    cb(snap.docs.map((d) => parseRule(d.id, d.data())).sort((a, b) => a.nextDate.localeCompare(b.nextDate)))
  }, onError), () => cb([]))
}

const ruleMap = (r: RecurringRule) => ({
  title: r.title, amount: r.amount, type: r.type, categoryId: r.categoryId, paymentMethod: r.paymentMethod,
  frequency: r.frequency, nextDate: toTimestamp(r.nextDate), active: r.active, createdBy: r.createdBy,
})

export async function saveRule(bookId: string, r: RecurringRule) {
  if (!r.id) await setDoc(doc(rules(bookId)), ruleMap(r))
  else await setDoc(doc(rules(bookId), r.id), ruleMap(r))
}

export const deleteRule = (bookId: string, ruleId: string) => deleteDoc(doc(rules(bookId), ruleId))

/**
 * Posts every due recurring transaction. Each rule runs in a Firestore transaction so two
 * devices (phone and browser) never double-post. Returns the titles posted.
 */
export async function processDueRules(bookId: string, uid: string, userName: string): Promise<string[]> {
  const today = todayIso()
  const due = (await getDocs(query(rules(bookId), where('active', '==', true)))).docs
    .map((d) => parseRule(d.id, d.data())).filter((r) => r.nextDate <= today)
  const posted: string[] = []
  for (const rule of due) {
    try {
      const ruleRef = doc(rules(bookId), rule.id)
      const count = await runTransaction(db(), async (t) => {
        const fresh = parseRule(rule.id, (await t.get(ruleRef)).data() ?? {})
        let next = fresh.nextDate
        let n = 0
        while (next <= today && n < 60) {
          t.set(doc(txs(bookId)), {
            ...txMap({
              id: '', type: fresh.type, amount: fresh.amount, title: fresh.title, categoryId: fresh.categoryId,
              note: `Auto-added (${fresh.frequency})`, paymentMethod: fresh.paymentMethod, date: next,
              paidBy: fresh.createdBy, createdBy: uid, createdByName: userName, createdAtMillis: 0,
              recurringId: fresh.id, splitType: 'equal', splits: {},
            }),
            createdAt: serverTimestamp(), updatedAt: serverTimestamp(), updatedBy: uid,
          })
          next = nextDate(fresh.frequency, next)
          n++
        }
        if (n > 0) t.update(ruleRef, { nextDate: toTimestamp(next) })
        return n
      })
      if (count > 0) posted.push(rule.title)
    } catch { /* another device posted it first, or no permission: skip */ }
  }
  return posted
}

// ------------------------------------------------------------------ User profile

export async function saveUserDoc(u: User, name?: string) {
  await setDoc(doc(db(), 'users', u.uid), {
    name: name ?? displayName(u), email: (u.email ?? '').toLowerCase(), photoUrl: u.photoURL ?? null,
    updatedAt: serverTimestamp(),
  }, { merge: true })
}

export const addPushToken = (uid: string, token: string) =>
  setDoc(doc(db(), 'users', uid), { fcmTokens: arrayUnion(token) }, { merge: true })

export const removePushToken = (uid: string, token: string) =>
  updateDoc(doc(db(), 'users', uid), { fcmTokens: arrayRemove(token) })
