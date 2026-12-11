// Mirrors app/.../data/Analytics.kt so the web and phone show identical numbers.
import type { Category } from './categories'
import { addMonths, dayOfMonth, daysInMonth, monthOf, todayIso } from './dates'
import { category, memberName, people, settledTo, type Book, type Transaction, type TxType } from './models'

export interface MonthSummary { income: number; expense: number; balance: number }
export interface CategoryTotal { category: Category; amount: number; share: number; count: number }
export interface PersonBalance {
  id: string; name: string; isGuest: boolean
  paid: number; share: number; sent: number; received: number
  /** Positive: the group owes them. Negative: they owe the group. */
  net: number
}
export interface MemberShare { uid: string; name: string; paid: number; fairShare: number; balance: number }
export interface Settlement { fromUid: string; toUid: string; amount: number }
export interface BudgetStatus { budget: number; spent: number; ratio: number; remaining: number }

export const round2 = (v: number) => Math.round(v * 100) / 100
const sum = (xs: number[]) => xs.reduce((a, b) => a + b, 0)

export function summary(txs: Transaction[]): MonthSummary {
  const income = sum(txs.filter((t) => t.type === 'income').map((t) => t.amount))
  const expense = sum(txs.filter((t) => t.type === 'expense').map((t) => t.amount))
  return { income, expense, balance: income - expense }
}

export const inMonth = (txs: Transaction[], month: string) => txs.filter((t) => monthOf(t.date) === month)

export function byCategory(book: Book, txs: Transaction[], type: TxType = 'expense'): CategoryTotal[] {
  const filtered = txs.filter((t) => t.type === type)
  const total = sum(filtered.map((t) => t.amount))
  const groups = new Map<string, Transaction[]>()
  filtered.forEach((t) => groups.set(t.categoryId, [...(groups.get(t.categoryId) ?? []), t]))
  return [...groups.entries()]
    .map(([id, list]) => {
      const s = sum(list.map((t) => t.amount))
      return { category: category(book, id), amount: s, share: total > 0 ? s / total : 0, count: list.length }
    })
    .sort((a, b) => b.amount - a.amount)
}

export function monthlyTrend(txs: Transaction[], end: string, count: number): [string, MonthSummary][] {
  return Array.from({ length: count }, (_, i) => {
    const m = addMonths(end, i - count + 1)
    return [m, summary(inMonth(txs, m))]
  })
}

export function dailyExpenses(txs: Transaction[], month: string): number[] {
  const days = Array.from({ length: daysInMonth(month) }, () => 0)
  txs.filter((t) => t.type === 'expense' && monthOf(t.date) === month)
    .forEach((t) => { days[dayOfMonth(t.date) - 1] += t.amount })
  return days
}

// ------------------------------------------------------------ Splitting

/**
 * How much of [tx] each person owes. Splits with no entries fall back to "equally among
 * [everyone]". Equal splits hand out leftover cents one at a time so parts add up exactly.
 */
export function shareOf(tx: Transaction, everyone: string[]): Record<string, number> {
  if (tx.type !== 'expense') return {}
  const splits = Object.fromEntries(Object.entries(tx.splits).filter(([, v]) => v > 0))
  // Sorted so the leftover cent lands on the same person on every device (Android sorts too).
  const keys = Object.keys(splits).sort()
  if (keys.length === 0 || tx.splitType === 'equal') {
    const ids = keys.length ? keys : everyone
    if (ids.length === 0) return {}
    const cents = Math.round(tx.amount * 100)
    const base = Math.floor(cents / ids.length)
    const extra = cents % ids.length
    return Object.fromEntries(ids.map((id, i) => [id, (base + (i < extra ? 1 : 0)) / 100]))
  }
  if (tx.splitType === 'exact') return splits
  const total = sum(Object.values(splits))
  return Object.fromEntries(Object.entries(splits).map(([id, w]) => [id, round2((tx.amount * w) / total)]))
}

/** Everyone's position in a split book across all-time [txs]. */
export function balances(book: Book, txs: Transaction[]): PersonBalance[] {
  const everyone = people(book).map((p) => p.id)
  const paid = new Map<string, number>()
  const share = new Map<string, number>()
  const sent = new Map<string, number>()
  const received = new Map<string, number>()
  const add = (m: Map<string, number>, k: string, v: number) => m.set(k, (m.get(k) ?? 0) + v)
  for (const tx of txs) {
    if (tx.type === 'expense') {
      add(paid, tx.paidBy, tx.amount)
      Object.entries(shareOf(tx, everyone)).forEach(([id, v]) => add(share, id, v))
    } else if (tx.type === 'settlement') {
      const to = settledTo(tx)
      if (!to) continue
      add(sent, tx.paidBy, tx.amount)
      add(received, to, tx.amount)
    }
  }
  // Include people who have left but still appear in old expenses.
  const ids = [...new Set([...everyone, ...paid.keys(), ...share.keys(), ...sent.keys(), ...received.keys()])]
  return ids.map((id) => {
    const p = round2(paid.get(id) ?? 0), s = round2(share.get(id) ?? 0)
    const se = round2(sent.get(id) ?? 0), r = round2(received.get(id) ?? 0)
    return {
      id, name: memberName(book, id), isGuest: id in book.guests,
      paid: p, share: s, sent: se, received: r, net: round2(p - s + se - r),
    }
  })
}

/** Who paid what for shared expenses this period. */
export function memberShares(book: Book, txs: Transaction[]): MemberShare[] {
  if (book.memberIds.length === 0) return []
  return balances(book, txs.filter((t) => t.type === 'expense'))
    .filter((b) => book.memberIds.includes(b.id) || b.paid > 0 || b.share > 0)
    .map((b) => ({ uid: b.id, name: b.name, paid: b.paid, fairShare: b.share, balance: b.paid - b.share }))
    .sort((a, b) => b.paid - a.paid)
}

/** Fewest practical payments: the person who owes most pays the person owed most, repeatedly. */
export function settle(nets: Record<string, number>): Settlement[] {
  const byAmount = (a: [string, number], b: [string, number]) => b[1] - a[1]
  const debtors = Object.entries(nets).filter(([, v]) => v < -0.009).map(([k, v]): [string, number] => [k, -v]).sort(byAmount)
  const creditors = Object.entries(nets).filter(([, v]) => v > 0.009).sort(byAmount)
  const result: Settlement[] = []
  while (debtors.length && creditors.length) {
    const [d, owe] = debtors[0]
    const [c, due] = creditors[0]
    const pay = round2(Math.min(owe, due))
    if (pay >= 0.01) result.push({ fromUid: d, toUid: c, amount: pay })
    debtors[0] = [d, owe - pay]
    creditors[0] = [c, due - pay]
    if (debtors[0][1] < 0.01) debtors.shift()
    if (creditors[0][1] < 0.01) creditors.shift()
    debtors.sort(byAmount)
    creditors.sort(byAmount)
  }
  return result
}

export const settlementsFor = (list: PersonBalance[]) => settle(Object.fromEntries(list.map((b) => [b.id, b.net])))
export const settlementsForShares = (list: MemberShare[]) => settle(Object.fromEntries(list.map((s) => [s.uid, s.balance])))

const status = (budget: number, spent: number): BudgetStatus =>
  ({ budget, spent, ratio: budget <= 0 ? 0 : spent / budget, remaining: budget - spent })

export const budgetStatus = (book: Book, monthTxs: Transaction[]) => status(book.monthlyBudget, summary(monthTxs).expense)

export function categoryBudgetStatus(book: Book, monthTxs: Transaction[]): [Category, BudgetStatus][] {
  const spent = new Map<string, number>()
  monthTxs.filter((t) => t.type === 'expense').forEach((t) => spent.set(t.categoryId, (spent.get(t.categoryId) ?? 0) + t.amount))
  return Object.entries(book.categoryBudgets)
    .map(([id, b]): [Category, BudgetStatus] => [category(book, id), status(b, spent.get(id) ?? 0)])
    .sort((a, b) => b[1].ratio - a[1].ratio)
}

/** Average daily spend so far this month, projected to month end. */
export function projectedSpend(monthTxs: Transaction[], month: string, today = todayIso()): number | null {
  if (monthOf(today) !== month) return null
  return (summary(monthTxs).expense / dayOfMonth(today)) * daysInMonth(month)
}

export function paymentMethods(txs: Transaction[]): [string, number][] {
  const m = new Map<string, number>()
  txs.filter((t) => t.type === 'expense').forEach((t) => m.set(t.paymentMethod, (m.get(t.paymentMethod) ?? 0) + t.amount))
  return [...m.entries()].sort((a, b) => b[1] - a[1])
}
