// Mirrors app/.../assistant/Tools.kt: the only way the assistant reads or proposes data. Every number
// comes from analytics.ts, never from the model, so answers match the rest of the app exactly.
import * as A from './analytics'
import { INCOME_CATEGORIES, OTHER, categoryName } from './categories'
import { dateOf, firstDay, monthOf } from './dates'
import { formatMoney } from './format'
import { language, localDigits, locale, t, tn } from './i18n'
import {
  PAYMENT_METHODS, bookAccess, canAdd, category as categoryOf, memberName, type Book, type Transaction, type TxType,
} from './models'
import * as Q from './quickEntry'
import type { DraftEntry } from './quickEntry'
import { ROLES } from './roles'

/** What a tool can see: the open book, its entries and who is asking. */
export interface ToolContext { book: Book; txs: Transaction[]; myUid: string | null; today: string }

export type ToolArgs = Record<string, unknown>

/**
 * A tool's answer. `text` is complete sentences in the app's language, shown as-is when there is no model.
 * `data` is the same facts for the model to phrase. `draft` is an entry for the user to confirm.
 */
export interface ToolResult { text: string; data: Record<string, unknown>; draft: DraftEntry | null; failed: boolean }

const ok = (text: string, data: Record<string, unknown> = {}, draft: DraftEntry | null = null): ToolResult => ({ text, data, draft, failed: false })
const fail = (text: string): ToolResult => ({ text, data: {}, draft: null, failed: true })

interface ToolParam { name: string; type: string; description: string; required?: boolean }
interface ToolSpec { name: string; description: string; params: ToolParam[] }

export const TOOL_SPECS: ToolSpec[] = [
  {
    name: 'spending', description: 'Totals spent and earned in a month, optionally for one category, with the top categories.',
    params: [
      { name: 'month', type: 'string', description: 'The user\'s words: "this month", "last month", "november", or "2026-11". Default: this month.' },
      { name: 'category', type: 'string', description: 'A category name or word like "food". Leave out for all categories.' },
    ],
  },
  {
    name: 'budgetStatus', description: 'The monthly budget and per-category budgets: how much is used and left.',
    params: [{ name: 'month', type: 'string', description: 'Which month. Default: this month.' }],
  },
  { name: 'balances', description: 'In a split book: who owes whom and the payments that settle everyone up.', params: [] },
  {
    name: 'findEntries', description: 'Finds individual entries, newest first.',
    params: [
      { name: 'text', type: 'string', description: 'Words to match in the title or note.' },
      { name: 'category', type: 'string', description: 'A category name or word.' },
      { name: 'month', type: 'string', description: 'Which month.' },
      { name: 'minAmount', type: 'number', description: 'Only entries of at least this amount.' },
      { name: 'largest', type: 'boolean', description: 'Sort by amount, largest first, instead of by date.' },
      { name: 'type', type: 'string', description: '"expense", "income" or "all". Default all, but expenses when largest is true.' },
      { name: 'limit', type: 'number', description: 'How many to return, 1–10. Default 5.' },
    ],
  },
  {
    name: 'trend',
    description: 'Spending for each of the last few months. Use it for averages, for comparing months, and for whether spending is going up or down.',
    params: [
      { name: 'months', type: 'number', description: 'How many months, 2–12. Default 6.' },
      { name: 'category', type: 'string', description: 'Only this category.' },
    ],
  },
  {
    name: 'draftEntry', description: 'Prepares a new expense or income for the user to check and save. Never saves by itself.',
    params: [
      { name: 'amount', type: 'number', description: 'The amount, a plain number.', required: true },
      { name: 'title', type: 'string', description: 'Short title, e.g. "Lunch".' },
      { name: 'category', type: 'string', description: 'A category from the list.' },
      { name: 'type', type: 'string', description: '"expense" or "income". Default expense.' },
      { name: 'paymentMethod', type: 'string', description: `One of: ${PAYMENT_METHODS.join(', ')}.` },
      { name: 'date', type: 'string', description: 'The user\'s own words for the day, copied exactly ("yesterday", "monday", "2 days ago", "5 dec"). Don\'t calculate dates. Leave out for today.' },
      { name: 'paidBy', type: 'string', description: 'Split books: the member\'s name who paid. Default: me.' },
    ],
  },
]

/** "draft_Entry", "DraftEntry", "draft entry" → "draftEntry". Small models vary the spelling. */
export function canonicalName(name: string): string {
  const key = name.toLowerCase().replace(/[^a-z]/g, '')
  return TOOL_SPECS.find((s) => s.name.toLowerCase() === key)?.name ?? name
}

/** A month or category the user named that can't be read. Its message is shown to the user. */
class BadArgument extends Error {}

export function runTool(name: string, args: ToolArgs, ctx: ToolContext): ToolResult {
  try {
    switch (canonicalName(name)) {
      case 'spending': return spending(args, ctx)
      case 'budgetStatus': return budget(args, ctx)
      case 'balances': return whoOwes(ctx)
      case 'findEntries': return findEntries(args, ctx)
      case 'trend': return trend(args, ctx)
      case 'draftEntry': return draftEntry(args, ctx)
      default: return fail(t("I don't have a tool called “{0}”.", name))
    }
  } catch (e) {
    if (e instanceof BadArgument) return fail(e.message)
    return fail(t("That didn't work: {0}.", e instanceof Error ? e.message : String(e)))
  }
}

// ---------------------------------------------------------------- labels

const part = (iso: string, o: Intl.DateTimeFormatOptions) => dateOf(iso).toLocaleDateString(locale(), o)
const monthLabel = (m: string) => part(firstDay(m), { month: 'long', year: 'numeric' })
const shortMonth = (m: string) => part(firstDay(m), { month: 'short' })
/** "3 Dec" in English whatever the browser's region, and each language's own order otherwise. */
const dayLabel = (iso: string) => language() === 'en' ? `${Number(iso.slice(8))} ${part(iso, { month: 'short' })}` : part(iso, { day: 'numeric', month: 'short' })
const percent = (ratio: number) => localDigits(`${Math.trunc(ratio * 100)}%`)
const capital = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)
const signedMoney = (ctx: ToolContext) => (v: number) => formatMoney(v, ctx.book.currency)

// ---------------------------------------------------------------- argument helpers

const EMPTY_WORDS = new Set(['null', 'all', 'any', 'everything', 'none'])

function str(args: ToolArgs, key: string): string | null {
  const v = args[key]
  if (typeof v === 'number') return String(v)
  if (typeof v !== 'string') return null
  const s = v.trim()
  return s && !EMPTY_WORDS.has(s.toLowerCase()) ? s : null
}

function num(args: ToolArgs, key: string): number | null {
  const v = args[key]
  if (typeof v === 'number') return Number.isFinite(v) ? v : null
  return typeof v === 'string' ? Q.amount(v) : null
}

const bool = (args: ToolArgs, key: string) => args[key] === true || String(args[key]).toLowerCase() === 'true'

/** The month asked about. A month that can't be read is an error, never quietly "this month". */
function monthArg(args: ToolArgs, ctx: ToolContext): string {
  const w = str(args, 'month')
  if (!w) return monthOf(ctx.today)
  const m = Q.month(w, ctx.today)
  if (!m) throw new BadArgument(t("I can only look at one month here, and I couldn't tell which month “{0}” is. Try a month name like “November”.", w))
  return m
}

function categoryArg(args: ToolArgs, ctx: ToolContext) {
  const w = str(args, 'category')
  if (!w) return null
  const c = Q.category(ctx.book, w)
  if (!c) throw new BadArgument(t("There's no category like “{0}” in {1}.", w, ctx.book.name))
  return c
}

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, Math.trunc(v)))

// ---------------------------------------------------------------- tools

function spending(args: ToolArgs, ctx: ToolContext): ToolResult {
  const money = signedMoney(ctx)
  const m = monthArg(args, ctx)
  const monthTxs = A.inMonth(ctx.txs, m)
  const cat = categoryArg(args, ctx)
  if (cat) {
    const list = monthTxs.filter((t) => t.categoryId === cat.id && t.type !== 'settlement')
    const total = list.reduce((a, t) => a + t.amount, 0)
    const limit = ctx.book.categoryBudgets[cat.id]
    const limitText = limit === undefined ? ''
      : ' ' + (total <= limit ? t('Its budget is {0}, so {1} is left.', money(limit), money(limit - total))
        : t('Its budget is {0}, so you are {1} over.', money(limit), money(total - limit)))
    return ok(
      (cat.forIncome
        ? tn('You earned from {1} {2} in {3} across {0} entry.', 'You earned from {1} {2} in {3} across {0} entries.', list.length, categoryName(cat), money(total), monthLabel(m))
        : tn('You spent on {1} {2} in {3} across {0} entry.', 'You spent on {1} {2} in {3} across {0} entries.', list.length, categoryName(cat), money(total), monthLabel(m))) + limitText,
      { month: monthLabel(m), category: cat.name, total: money(total), entries: list.length, budget: limit === undefined ? null : money(limit) },
    )
  }
  const s = A.summary(monthTxs)
  const top = A.byCategory(ctx.book, monthTxs).slice(0, 3)
  const topText = top.length ? ' ' + t('Biggest: {0}.', top.map((c) => `${categoryName(c.category)} ${money(c.amount)}`).join(', ')) : ''
  return ok(
    t('In {0} you spent {1} and earned {2}, so the balance is {3}.', monthLabel(m), money(s.expense), money(s.income), money(s.balance)) + topText,
    {
      month: monthLabel(m), spent: money(s.expense), earned: money(s.income), balance: money(s.balance),
      topCategories: top.map((c) => ({ category: c.category.name, amount: money(c.amount), share: percent(c.share) })),
    },
  )
}

function budget(args: ToolArgs, ctx: ToolContext): ToolResult {
  const money = signedMoney(ctx)
  const m = monthArg(args, ctx)
  const monthTxs = A.inMonth(ctx.txs, m)
  const overall = A.budgetStatus(ctx.book, monthTxs)
  const cats = A.categoryBudgetStatus(ctx.book, monthTxs)
  if (overall.budget <= 0 && !cats.length) {
    return ok(
      t('{0} has no budget yet. You spent {1} in {2}. You can set one in More → Budgets.', ctx.book.name, money(overall.spent), monthLabel(m)),
      { month: monthLabel(m), budget: null, spent: money(overall.spent) },
    )
  }
  const projected = A.projectedSpend(monthTxs, m, ctx.today)
  const parts: string[] = []
  if (overall.budget > 0) {
    parts.push(overall.remaining >= 0
      ? t("You've used {0} of {1} ({2}) in {3}, so {4} is left.", money(overall.spent), money(overall.budget), percent(overall.ratio), monthLabel(m), money(overall.remaining))
      : t("You're {0} over the {1} budget for {2}.", money(-overall.remaining), money(overall.budget), monthLabel(m)))
    if (projected !== null && projected > overall.budget && overall.remaining >= 0) {
      parts.push(t("At this pace you'd reach about {0} by month end.", money(projected)))
    }
  }
  const over = cats.filter(([, s]) => s.remaining < 0)
  if (over.length) parts.push(t('Over budget: {0}.', over.map(([c, s]) => t('{0} by {1}', categoryName(c), money(-s.remaining))).join(', ')))
  const close = cats.filter(([, s]) => s.remaining >= 0 && s.ratio >= 0.8)
  if (close.length) parts.push(t('Close to the limit: {0}.', close.map(([c, s]) => `${categoryName(c)} (${percent(s.ratio)})`).join(', ')))
  // Only category budgets, all comfortable: Android says nothing here, which reads as a broken answer.
  if (!parts.length) parts.push(t('Every category budget is on track in {0}: {1}.', monthLabel(m), cats.map(([c, s]) => t('{0} {1} used', categoryName(c), percent(s.ratio))).join(', ')))
  return ok(parts.join(' '), {
    month: monthLabel(m),
    budget: overall.budget > 0 ? money(overall.budget) : null,
    spent: money(overall.spent),
    left: overall.budget > 0 ? money(overall.remaining) : null,
    projectedMonthEnd: projected === null ? null : money(projected),
    categories: cats.map(([c, s]) => ({ category: c.name, budget: money(s.budget), spent: money(s.spent), used: percent(s.ratio) })),
  })
}

function whoOwes(ctx: ToolContext): ToolResult {
  const money = signedMoney(ctx)
  if (!ctx.book.splitMode) {
    return ok(t("{0} isn't a split book, so nobody owes anyone here. Turn on Split expenses in More to track who paid.", ctx.book.name))
  }
  const list = A.balances(ctx.book, ctx.txs)
  const plan = A.settlementsFor(list)
  const name = (id: string) => (id === ctx.myUid ? 'you' : memberName(ctx.book, id))
  const mine = list.find((b) => b.id === ctx.myUid)?.net ?? 0
  const me = mine > 0.005 ? t('The group owes you {0}.', money(mine)) : mine < -0.005 ? t('You owe {0}.', money(-mine)) : t("You're settled up.")
  const pays = (s: A.Settlement) => (s.fromUid === ctx.myUid ? t('You pay {0} {1}', memberName(ctx.book, s.toUid), money(s.amount))
    : s.toUid === ctx.myUid ? t('{0} pays you {1}', memberName(ctx.book, s.fromUid), money(s.amount))
      : t('{0} pays {1} {2}', memberName(ctx.book, s.fromUid), memberName(ctx.book, s.toUid), money(s.amount)))
  const planText = plan.length
    ? ' ' + t('To settle: {0}.', plan.map(pays).join('; '))
    : ' ' + t('Everyone is settled up.')
  return ok(me + planText, {
    you: money(mine),
    balances: list.map((b) => ({ name: name(b.id), net: money(b.net) })),
    settleUp: plan.map((s) => ({ from: name(s.fromUid), to: name(s.toUid), amount: money(s.amount) })),
  })
}

function findEntries(args: ToolArgs, ctx: ToolContext): ToolResult {
  const money = signedMoney(ctx)
  const largest = bool(args, 'largest')
  const type = str(args, 'type')?.toLowerCase() ?? (largest ? 'expense' : 'all')
  const only: TxType | null = type === 'income' ? 'income' : type.startsWith('expense') ? 'expense' : null
  let list = ctx.txs.filter((t) => (only ? t.type === only : t.type !== 'settlement'))
  const described: string[] = []
  if (str(args, 'month')) {
    const m = monthArg(args, ctx)
    list = A.inMonth(list, m)
    described.push(t('in {0}', monthLabel(m)))
  }
  const cat = categoryArg(args, ctx)
  if (cat) {
    list = list.filter((t) => t.categoryId === cat.id)
    described.push(t('in {0}', categoryName(cat)))
  }
  const text = str(args, 'text')
  if (text) {
    const q = Q.normalize(text)
    list = list.filter((t) => Q.normalize(t.title).includes(q) || Q.normalize(t.note).includes(q))
    described.push(t('matching “{0}”', text))
  }
  const min = num(args, 'minAmount')
  if (min !== null) {
    list = list.filter((t) => t.amount >= min)
    described.push(t('of at least {0}', money(min)))
  }
  const sorted = [...list].sort((a, b) => (largest ? b.amount - a.amount
    : a.date === b.date ? b.createdAtMillis - a.createdAtMillis : a.date < b.date ? 1 : -1))
  const shown = sorted.slice(0, clamp(num(args, 'limit') ?? 5, 1, 10))
  const what = described.length ? ` ${described.join(' ')}` : ''
  const found = (k: number) => (only === 'income' ? tn('{0} income entry', '{0} income entries', k)
    : only === 'expense' ? tn('{0} expense', '{0} expenses', k) : tn('{0} entry', '{0} entries', k))
  if (!shown.length) {
    return ok(`${only === 'income' ? t('I found no income entries') : only === 'expense' ? t('I found no expenses') : t('I found no entries')}${what}.`, { count: 0 })
  }
  const lines = shown.map((x) =>
    `• ${dayLabel(x.date)}, ${x.title.trim() || categoryName(categoryOf(ctx.book, x.categoryId))}: ${x.type === 'income' ? '+' : ''}${money(x.amount)}`)
  const more = list.length > shown.length ? `, ${largest ? t('the largest {0}', shown.length) : t('the latest {0}', shown.length)}:` : ':'
  return ok(`${found(list.length)}${what}${more}\n${lines.join('\n')}`, {
    count: list.length,
    entries: shown.map((t) => ({
      date: t.date, title: t.title, category: categoryOf(ctx.book, t.categoryId).name, amount: money(t.amount), type: t.type,
      by: memberName(ctx.book, t.paidBy),
    })),
  })
}

function trend(args: ToolArgs, ctx: ToolContext): ToolResult {
  const money = signedMoney(ctx)
  const n = clamp(num(args, 'months') ?? 6, 2, 12)
  const cat = categoryArg(args, ctx)
  const txs = cat ? ctx.txs.filter((t) => t.categoryId === cat.id) : ctx.txs
  const rows = A.monthlyTrend(txs, monthOf(ctx.today), n)
  const spent = ([, s]: [string, A.MonthSummary]) => s.expense
  const average = rows.reduce((a, r) => a + spent(r), 0) / n
  const high = rows.reduce((a, r) => (spent(r) > spent(a) ? r : a))
  const low = rows.reduce((a, r) => (spent(r) < spent(a) ? r : a))
  const last = rows[n - 1], prev = rows[n - 2]
  const change = spent(prev) > 0 ? Math.trunc(((spent(last) - spent(prev)) / spent(prev)) * 100) : null
  return ok(
    `${cat ? t('Over the last {0} months you spent an average of {1} a month on {2}.', n, money(average), categoryName(cat))
      : t('Over the last {0} months you spent an average of {1} a month.', n, money(average))} ` +
      t('Highest: {0} ({1}); lowest: {2} ({3}).', shortMonth(high[0]), money(spent(high)), shortMonth(low[0]), money(spent(low))) +
      (change === null ? '' : ' ' + (change >= 0 ? t('{0} so far is up {1}% on {2}.', shortMonth(last[0]), change, shortMonth(prev[0]))
        : t('{0} so far is down {1}% on {2}.', shortMonth(last[0]), -change, shortMonth(prev[0])))),
    {
      category: cat?.name ?? null, average: money(average),
      months: rows.map(([m, s]) => ({ month: monthLabel(m), spent: money(s.expense), earned: money(s.income) })),
      changeVsPreviousMonth: change === null ? null : `${change}%`,
    },
  )
}

/** Vague categories, which give way to a specific one when there is a better clue. */
export const GENERIC_CATEGORIES = new Set([OTHER.id, INCOME_CATEGORIES[INCOME_CATEGORIES.length - 1].id])

function draftEntry(args: ToolArgs, ctx: ToolContext): ToolResult {
  const money = signedMoney(ctx)
  const amount = num(args, 'amount')
  if (amount === null || amount <= 0 || amount >= 1e12) return fail(t('How much was it? I need an amount to add an entry.'))
  const type: 'income' | 'expense' = str(args, 'type')?.toLowerCase() === 'income' ? 'income' : 'expense'
  if (!canAdd(ctx.book, ctx.myUid, type)) {
    const role = t(ROLES[bookAccess(ctx.book, ctx.myUid).role].label)
    return fail(type === 'income' ? t("Your role ({0}) can't add income in {1}. Ask an admin.", role, ctx.book.name)
      : t("Your role ({0}) can't add expenses in {1}. Ask an admin.", role, ctx.book.name))
  }
  const title = str(args, 'title')
  // A vague category ("Income", "Other") yields to a specific one from the title ("Dividend" → Investment).
  const named = Q.category(ctx.book, str(args, 'category'), type)
  const cat = (named && !GENERIC_CATEGORIES.has(named.id) ? named : null)
    ?? Q.category(ctx.book, title, type) ?? named
    ?? (type === 'income' ? INCOME_CATEGORIES[INCOME_CATEGORIES.length - 1] : OTHER)
  const said = Q.date(str(args, 'date'), ctx.today)
  const date = said && said <= ctx.today ? said : ctx.today
  const paymentMethod = Q.paymentMethod(str(args, 'paymentMethod')) ?? PAYMENT_METHODS[0]
  const paidBy = ctx.book.splitMode ? Q.person(ctx.book, str(args, 'paidBy'), ctx.myUid) : null
  const draft: DraftEntry = { type, amount, title: title ? capital(title) : categoryName(cat), categoryId: cat.id, paymentMethod, date, paidBy }
  const by = paidBy ? `, ${t('paid by {0}', paidBy === ctx.myUid ? t('you') : memberName(ctx.book, paidBy))}` : ''
  return ok(
    `${t('Ready to add: {0}, {1} in {2}, {3}, {4}', draft.title, money(amount), categoryName(cat), t(paymentMethod), date === ctx.today ? t('today') : dayLabel(date))}${by}. ${t('Check it and press Save.')}`,
    { amount: money(amount), title: draft.title, category: cat.name, date, paymentMethod },
    draft,
  )
}
