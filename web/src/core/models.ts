// Mirrors app/.../data/Models.kt: the same Firestore documents, parsed the same way.
import { DEFAULT_CATEGORIES, OTHER, categoryName, parseCategory, type Category } from './categories'
import { addDays, addMonthsToDate, isoOf, todayIso } from './dates'
import {
  DEFAULT_ACCESS, EXPENSE_PERMS, INCOME_PERMS, LEGACY_ACCESS, accessOf as roleAccess, emailKey, hasPerm,
  parseAccess, type Access, type Permission,
} from './roles'
import { t } from './i18n'

export type TxType = 'expense' | 'income' | 'settlement'
export type SplitType = 'equal' | 'exact' | 'shares'
export type Frequency = 'daily' | 'weekly' | 'monthly' | 'yearly'

export const FREQUENCIES: { key: Frequency; label: string }[] = [
  { key: 'daily', label: 'Daily' },
  { key: 'weekly', label: 'Weekly' },
  { key: 'monthly', label: 'Monthly' },
  { key: 'yearly', label: 'Yearly' },
]

export const SPLIT_TYPES: { key: SplitType; label: string }[] = [
  { key: 'equal', label: 'Equally' },
  { key: 'exact', label: 'Exact amounts' },
  { key: 'shares', label: 'By shares' },
]

export function nextDate(freq: Frequency, iso: string): string {
  switch (freq) {
    case 'daily': return addDays(iso, 1)
    case 'weekly': return addDays(iso, 7)
    case 'monthly': return addMonthsToDate(iso, 1)
    case 'yearly': return addMonthsToDate(iso, 12)
  }
}

export const GUEST_PREFIX = 'guest_'
export const PAYMENT_METHODS = ['Cash', 'Card', 'Bank', 'Mobile banking', 'Other']

export interface Member { uid: string; name: string; email: string; photoUrl: string | null }
export interface Person { id: string; name: string; isGuest: boolean }

export interface Book {
  id: string
  name: string
  emoji: string
  currency: string
  ownerId: string
  memberIds: string[]
  members: Record<string, Member>
  invitedEmails: string[]
  inviteCode: string
  monthlyBudget: number
  categoryBudgets: Record<string, number>
  customCategories: Category[]
  splitMode: boolean
  guests: Record<string, string>
  roles: Record<string, Access>
  inviteRoles: Record<string, Access>
  codeAccess: Access
}

export interface Transaction {
  id: string
  type: TxType
  amount: number
  title: string
  categoryId: string
  note: string
  paymentMethod: string
  date: string
  paidBy: string
  createdBy: string
  createdByName: string
  createdAtMillis: number
  recurringId: string | null
  splitType: SplitType
  /** Empty means "equally among everyone in the book". */
  splits: Record<string, number>
}

export interface RecurringRule {
  id: string
  title: string
  amount: number
  type: TxType
  categoryId: string
  paymentMethod: string
  frequency: Frequency
  nextDate: string
  active: boolean
  createdBy: string
}

/** Anything with toDate(): a Firestore Timestamp. Kept structural so core has no Firebase import. */
type TimestampLike = { toDate(): Date }
const isTs = (v: unknown): v is TimestampLike => !!v && typeof (v as TimestampLike).toDate === 'function'
const str = (v: unknown, d = '') => (typeof v === 'string' ? v : d)
const num = (v: unknown, d = 0) => (typeof v === 'number' ? v : d)
const obj = (v: unknown): Record<string, unknown> => (v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, unknown>) : {})
const strList = (v: unknown) => (Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string') : [])
const numMap = (v: unknown) =>
  Object.fromEntries(Object.entries(obj(v)).filter(([, x]) => typeof x === 'number')) as Record<string, number>
const accessMap = (v: unknown) =>
  Object.fromEntries(Object.entries(obj(v)).flatMap(([k, x]) => { const a = parseAccess(x); return a ? [[k, a]] : [] }))

const txType = (v: unknown): TxType => (v === 'income' || v === 'settlement' ? v : 'expense')
const splitType = (v: unknown): SplitType => (v === 'exact' || v === 'shares' ? v : 'equal')
const frequency = (v: unknown): Frequency => (FREQUENCIES.some((f) => f.key === v) ? (v as Frequency) : 'monthly')

export function parseBook(id: string, d: Record<string, unknown>): Book {
  return {
    id,
    name: str(d.name, t('Untitled')),
    emoji: str(d.emoji, '💰'),
    currency: str(d.currency, 'USD'),
    ownerId: str(d.ownerId),
    memberIds: strList(d.memberIds),
    members: Object.fromEntries(Object.entries(obj(d.members)).map(([uid, m]) => {
      const mm = obj(m)
      return [uid, { uid, name: str(mm.name, t('Member')), email: str(mm.email), photoUrl: typeof mm.photoUrl === 'string' ? mm.photoUrl : null }]
    })),
    invitedEmails: strList(d.invitedEmails),
    inviteCode: str(d.inviteCode),
    monthlyBudget: num(d.monthlyBudget),
    categoryBudgets: numMap(d.categoryBudgets),
    customCategories: (Array.isArray(d.customCategories) ? d.customCategories : []).flatMap((c) => parseCategory(c) ?? []),
    splitMode: d.splitMode === true,
    guests: Object.fromEntries(Object.entries(obj(d.guests)).filter(([, v]) => typeof v === 'string')) as Record<string, string>,
    roles: accessMap(d.roles),
    inviteRoles: accessMap(d.inviteRoles),
    codeAccess: parseAccess(d.codeAccess) ?? DEFAULT_ACCESS,
  }
}

export function parseTransaction(id: string, d: Record<string, unknown>): Transaction {
  const createdBy = str(d.createdBy)
  const type = txType(d.type)
  return {
    id,
    type,
    amount: num(d.amount),
    title: str(d.title),
    categoryId: str(d.categoryId, OTHER.id),
    note: str(d.note),
    paymentMethod: str(d.paymentMethod, 'Cash'),
    date: isTs(d.date) ? isoOf(d.date.toDate()) : todayIso(),
    paidBy: str(d.paidBy, createdBy) || createdBy,
    createdBy,
    createdByName: str(d.createdByName),
    // Pending server timestamps read as null: treat brand-new local writes as "now".
    createdAtMillis: isTs(d.createdAt) ? d.createdAt.toDate().getTime() : Date.now(),
    recurringId: typeof d.recurringId === 'string' ? d.recurringId : null,
    splitType: splitType(d.splitType),
    splits: numMap(d.splits),
  }
}

export function parseRule(id: string, d: Record<string, unknown>): RecurringRule {
  return {
    id,
    title: str(d.title),
    amount: num(d.amount),
    type: txType(d.type),
    categoryId: str(d.categoryId, OTHER.id),
    paymentMethod: str(d.paymentMethod, 'Cash'),
    frequency: frequency(d.frequency),
    nextDate: isTs(d.nextDate) ? isoOf(d.nextDate.toDate()) : todayIso(),
    active: d.active !== false,
    createdBy: str(d.createdBy),
  }
}

/** For a settlement: who received the money. */
export const settledTo = (tx: Transaction): string | null =>
  tx.type === 'settlement' ? Object.keys(tx.splits)[0] ?? null : null

// ---------------------------------------------------------------- Book helpers

export function bookAccess(b: Book, uid: string | null | undefined): Access {
  if (!uid) return roleAccess('viewer')
  if (uid === b.ownerId) return roleAccess('owner')
  return b.roles[uid] ?? LEGACY_ACCESS
}

export const can = (b: Book, uid: string | null | undefined, p: Permission) => hasPerm(bookAccess(b, uid), p)

export const inviteAccess = (b: Book, email: string): Access => b.inviteRoles[emailKey(email)] ?? DEFAULT_ACCESS

const permsFor = (type: TxType) => (type === 'income' ? INCOME_PERMS : EXPENSE_PERMS)

export const canAdd = (b: Book, uid: string | null | undefined, type: TxType) => can(b, uid, permsFor(type)[0])

/** Edit anyone's entries, or your own if you're allowed to add that kind. */
export const canEdit = (b: Book, uid: string | null | undefined, tx: Transaction) =>
  can(b, uid, permsFor(tx.type)[1]) || (tx.createdBy === uid && canAdd(b, uid, tx.type))

export const canDelete = (b: Book, uid: string | null | undefined, tx: Transaction) =>
  can(b, uid, permsFor(tx.type)[2]) || (tx.createdBy === uid && canAdd(b, uid, tx.type))

export const canAddAnything = (b: Book, uid: string | null | undefined) =>
  canAdd(b, uid, 'expense') || canAdd(b, uid, 'income')

export const memberName = (b: Book, id: string | null | undefined) =>
  (id && (b.members[id]?.name ?? b.guests[id])) || t('Someone')

/** Members first (in join order), then guests. */
export function people(b: Book): Person[] {
  return [
    ...b.memberIds.map((id) => ({ id, name: memberName(b, id), isGuest: false })),
    ...Object.entries(b.guests)
      // Plain code-point order, the same as Kotlin's sortedBy { it.lowercase() }.
      .sort((x, y) => { const a = x[1].toLowerCase(), c = y[1].toLowerCase(); return a < c ? -1 : a > c ? 1 : 0 })
      .map(([id, name]) => ({ id, name, isGuest: true })),
  ]
}

export const categories = (b: Book) => [...DEFAULT_CATEGORIES, ...b.customCategories]
export const category = (b: Book, id: string | null | undefined): Category =>
  categories(b).find((c) => c.id === id) ?? OTHER

export const txLabel = (b: Book, tx: Transaction) => tx.type === 'settlement'
  ? t('{0} paid {1}', memberName(b, tx.paidBy), memberName(b, settledTo(tx)))
  : tx.title || categoryName(category(b, tx.categoryId))

export const sortTxs = (list: Transaction[]) =>
  list.sort((a, b) => (a.date === b.date ? b.createdAtMillis - a.createdAtMillis : a.date < b.date ? 1 : -1))
