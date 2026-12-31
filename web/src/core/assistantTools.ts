// Mirrors app/.../assistant/Tools.kt: the only way the assistant reads or proposes data. Every number
// comes from analytics.ts, never from the model, so answers match the rest of the app exactly.
import * as A from './analytics'
import { INCOME_CATEGORIES, OTHER } from './categories'
import { monthOf } from './dates'
import { formatMoney } from './format'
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
 * A tool's answer. `text` is complete plain English, shown as-is when there is no model.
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
      default: return fail(`I don't have a tool called “${name}”.`)
    }
  } catch (e) {
    if (e instanceof BadArgument) return fail(e.message)
    return fail(`That didn't work: ${e instanceof Error ? e.message : String(e)}.`)
  }
}

// ---------------------------------------------------------------- labels

// English whatever the browser's language, like the rest of the assistant's sentences.
const MONTH_NAMES = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']
const monthName = (m: string) => MONTH_NAMES[Number(m.slice(5, 7)) - 1]
const monthLabel = (m: string) => `${monthName(m)} ${m.slice(0, 4)}`
const shortMonth = (m: string) => monthName(m).slice(0, 3)
const dayLabel = (iso: string) => `${Number(iso.slice(8, 10))} ${shortMonth(iso)}`
const percent = (ratio: number) => `${Math.trunc(ratio * 100)}%`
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
  if (!m) throw new BadArgument(`I can only look at one month here, and I couldn't tell which month “${w}” is. Try a month name like “November”.`)
  return m
}

function categoryArg(args: ToolArgs, ctx: ToolContext) {
  const w = str(args, 'category')
  if (!w) return null
  const c = Q.category(ctx.book, w)
  if (!c) throw new BadArgument(`There's no category like “${w}” in ${ctx.book.name}.`)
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
      : ` Its budget is ${money(limit)}, so ${money(Math.abs(limit - total))} ${total <= limit ? 'is left' : 'over'}.`
    return ok(
      `You ${cat.forIncome ? 'earned from' : 'spent on'} ${cat.name} ${money(total)} in ${monthLabel(m)} across ${list.length} ${list.length === 1 ? 'entry' : 'entries'}.${limitText}`,
      { month: monthLabel(m), category: cat.name, total: money(total), entries: list.length, budget: limit === undefined ? null : money(limit) },
    )
  }
  const s = A.summary(monthTxs)
  const top = A.byCategory(ctx.book, monthTxs).slice(0, 3)
  const topText = top.length ? ` Biggest: ${top.map((c) => `${c.category.name} ${money(c.amount)}`).join(', ')}.` : ''
  return ok(
    `In ${monthLabel(m)} you spent ${money(s.expense)} and earned ${money(s.income)}, so the balance is ${money(s.balance)}.${topText}`,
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
      `${ctx.book.name} has no budget yet. You spent ${money(overall.spent)} in ${monthLabel(m)}. You can set one in More → Budgets.`,
      { month: monthLabel(m), budget: null, spent: money(overall.spent) },
    )
  }
  const projected = A.projectedSpend(monthTxs, m, ctx.today)
  const parts: string[] = []
  if (overall.budget > 0) {
    parts.push(overall.remaining >= 0
      ? `You've used ${money(overall.spent)} of ${money(overall.budget)} (${percent(overall.ratio)}) in ${monthLabel(m)}, so ${money(overall.remaining)} is left.`
      : `You're ${money(-overall.remaining)} over the ${money(overall.budget)} budget for ${monthLabel(m)}.`)
    if (projected !== null && projected > overall.budget && overall.remaining >= 0) {
      parts.push(`At this pace you'd reach about ${money(projected)} by month end.`)
    }
  }
  const over = cats.filter(([, s]) => s.remaining < 0)
  if (over.length) parts.push(`Over budget: ${over.map(([c, s]) => `${c.name} by ${money(-s.remaining)}`).join(', ')}.`)
  const close = cats.filter(([, s]) => s.remaining >= 0 && s.ratio >= 0.8)
  if (close.length) parts.push(`Close to the limit: ${close.map(([c, s]) => `${c.name} (${percent(s.ratio)})`).join(', ')}.`)
  // Only category budgets, all comfortable: Android says nothing here, which reads as a broken answer.
  if (!parts.length) parts.push(`Every category budget is on track in ${monthLabel(m)}: ${cats.map(([c, s]) => `${c.name} ${percent(s.ratio)} used`).join(', ')}.`)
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
    return ok(`${ctx.book.name} isn't a split book, so nobody owes anyone here. Turn on Split expenses in More to track who paid.`)
  }
  const list = A.balances(ctx.book, ctx.txs)
  const plan = A.settlementsFor(list)
  const name = (id: string) => (id === ctx.myUid ? 'you' : memberName(ctx.book, id))
  const mine = list.find((b) => b.id === ctx.myUid)?.net ?? 0
  const me = mine > 0.005 ? `The group owes you ${money(mine)}.` : mine < -0.005 ? `You owe ${money(-mine)}.` : "You're settled up."
  const verb = (id: string) => (id === ctx.myUid ? 'pay' : 'pays')
  const planText = plan.length
    ? ` To settle: ${plan.map((s) => `${capital(name(s.fromUid))} ${verb(s.fromUid)} ${name(s.toUid)} ${money(s.amount)}`).join('; ')}.`
    : ' Everyone is settled up.'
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
    described.push(`in ${monthLabel(m)}`)
  }
  const cat = categoryArg(args, ctx)
  if (cat) {
    list = list.filter((t) => t.categoryId === cat.id)
    described.push(`in ${cat.name}`)
  }
  const text = str(args, 'text')
  if (text) {
    const q = Q.normalize(text)
    list = list.filter((t) => Q.normalize(t.title).includes(q) || Q.normalize(t.note).includes(q))
    described.push(`matching “${text}”`)
  }
  const min = num(args, 'minAmount')
  if (min !== null) {
    list = list.filter((t) => t.amount >= min)
    described.push(`of at least ${money(min)}`)
  }
  const sorted = [...list].sort((a, b) => (largest ? b.amount - a.amount
    : a.date === b.date ? b.createdAtMillis - a.createdAtMillis : a.date < b.date ? 1 : -1))
  const shown = sorted.slice(0, clamp(num(args, 'limit') ?? 5, 1, 10))
  const what = described.length ? ` ${described.join(' ')}` : ''
  const [one, many] = only === 'income' ? ['income entry', 'income entries'] : only === 'expense' ? ['expense', 'expenses'] : ['entry', 'entries']
  if (!shown.length) return ok(`I found no ${many}${what}.`, { count: 0 })
  const lines = shown.map((t) =>
    `• ${dayLabel(t.date)}, ${t.title.trim() || categoryOf(ctx.book, t.categoryId).name}: ${t.type === 'income' ? '+' : ''}${money(t.amount)}`)
  const more = list.length > shown.length ? `, the ${largest ? 'largest' : 'latest'} ${shown.length}:` : ':'
  return ok(`${list.length} ${list.length === 1 ? one : many}${what}${more}\n${lines.join('\n')}`, {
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
    `Over the last ${n} months you spent an average of ${money(average)} a month${cat ? ` on ${cat.name}` : ''}. ` +
      `Highest: ${shortMonth(high[0])} (${money(spent(high))}); lowest: ${shortMonth(low[0])} (${money(spent(low))}).` +
      (change === null ? '' : ` ${shortMonth(last[0])} so far is ${change >= 0 ? 'up' : 'down'} ${Math.abs(change)}% on ${shortMonth(prev[0])}.`),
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
  if (amount === null || amount <= 0 || amount >= 1e12) return fail('How much was it? I need an amount to add an entry.')
  const type: 'income' | 'expense' = str(args, 'type')?.toLowerCase() === 'income' ? 'income' : 'expense'
  if (!canAdd(ctx.book, ctx.myUid, type)) {
    return fail(`Your role (${ROLES[bookAccess(ctx.book, ctx.myUid).role].label}) can't add ${type === 'income' ? 'income' : 'expenses'} in ${ctx.book.name}. Ask an admin.`)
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
  const draft: DraftEntry = { type, amount, title: title ? capital(title) : cat.name, categoryId: cat.id, paymentMethod, date, paidBy }
  const by = paidBy ? `, paid by ${paidBy === ctx.myUid ? 'you' : memberName(ctx.book, paidBy)}` : ''
  return ok(
    `Ready to add: ${draft.title}, ${money(amount)} in ${cat.name}, ${paymentMethod}, ${date === ctx.today ? 'today' : dayLabel(date)}${by}. Check it and press Save.`,
    { amount: money(amount), title: draft.title, category: cat.name, date, paymentMethod },
    draft,
  )
}
