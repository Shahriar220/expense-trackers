// Mirrors app/.../assistant/Assistant.kt. The built-in rules go first: when they understand the message
// (an entry like "lunch 350 bkash", or a common question) their answer is instant and exact. Everything
// else goes to the model, which picks a tool; the app computes the answer and the model phrases it.
// Without a model, or when it fails, the rules answer as best they can.
import { entryMessage, hits, help, isHowTo, systemPrompt, toolResultMessage } from './assistantBriefing'
import {
  GENERIC_CATEGORIES, TOOL_SPECS, canonicalName, runTool, type ToolArgs, type ToolContext, type ToolResult,
} from './assistantTools'
import { asciiDigits, inEnglish, t } from './i18n'
import { PAYMENT_METHODS, memberName } from './models'
import * as Q from './quickEntry'
import type { DraftEntry } from './quickEntry'

/** One line of a chat with the model. */
export interface Turn { fromUser: boolean; text: string }

/** Any text model that continues a chat: LiteRT-LM in the browser, a scripted fake in tests. */
export interface LlmEngine { generate(system: string, turns: Turn[]): Promise<string> }

/** What the assistant says back. `draft` opens the Add form filled in; nothing is saved without the user. */
export interface AssistantReply {
  text: string
  draft: DraftEntry | null
  /** The tool that produced the facts, and its arguments. */
  tool: string | null
  toolArgs: ToolArgs
  /** False when the answer came from the built-in rules instead of the model. */
  byModel: boolean
}

const MAX_STEPS = 3
export const MAX_HISTORY = 6

const reply = (text: string, more: Partial<AssistantReply> = {}): AssistantReply =>
  ({ text, draft: null, tool: null, toolArgs: {}, byModel: false, ...more })

export async function ask(engine: LlmEngine | null, question: string, history: Turn[], ctx: ToolContext): Promise<AssistantReply> {
  const q = question.trim()
  if (!q) return reply(t('Ask me about your spending, or tell me what you spent.'))
  if (!engine) return byRules(q, ctx)
  const sure = confident(q, ctx)
  if (sure) return sure
  try {
    return (await withModel(engine, q, history, ctx)) ?? byRules(q, ctx)
  } catch (e) {
    console.warn('The assistant model failed; answering with the built-in rules.', e)
    return byRules(q, ctx)
  }
}

// ---------------------------------------------------------------- with the model

async function withModel(engine: LlmEngine, q: string, history: Turn[], ctx: ToolContext): Promise<AssistantReply | null> {
  const system = systemPrompt(ctx)
  const isEntry = Q.parseEntry(q, ctx.book, ctx.myUid, ctx.today) !== null
  const turns: Turn[] = [...history.slice(-MAX_HISTORY), { fromUser: true, text: isEntry ? entryMessage(q) : q }]
  // `facts` is the same result in English, which is what the model reads; `result` is what people see.
  let last: { tool: string; args: ToolArgs; result: ToolResult; facts: ToolResult } | null = null
  const lastFacts = () => (last ? reply(last.result.text, { tool: last.tool, toolArgs: last.args }) : null)
  for (let step = 0; step < MAX_STEPS; step++) {
    const raw = await engine.generate(system, turns)
    const msg = parseModelMessage(raw)
    if (msg?.tool) {
      const { tool, args } = msg
      let result = runTool(tool, args, ctx)
      // A draft or a refusal needs no rewording: show it with the form.
      if (result.draft) {
        result = runTool('draftEntry', draftArgs(correctDraft(result.draft, q, ctx), ctx), ctx)
        return reply(result.text, { draft: result.draft, tool, toolArgs: args, byModel: true })
      }
      if (tool === 'draftEntry' || result.failed) return reply(result.text, { tool, toolArgs: args, byModel: true })
      const facts = inEnglish(() => runTool(tool, args, ctx))
      last = { tool, args, result, facts }
      turns.push({ fromUser: false, text: raw.trim() }, { fromUser: true, text: toolResultMessage(tool, facts) })
    } else if (msg?.reply) {
      if (!last) {
        // Answered without looking anything up. Fine for app help; for a money question, use the rules.
        const aboutMoney = !isHowTo(q) && (route(q, ctx) || Q.parseEntry(q, ctx.book, ctx.myUid, ctx.today))
        return aboutMoney ? null : reply(msg.reply, { byModel: true })
      }
      // Every number in the reply must come from the tool's result; otherwise show the result itself.
      return grounded(msg.reply, `${last.facts.text} ${JSON.stringify(last.facts.data)}`)
        ? reply(msg.reply, { tool: last.tool, toolArgs: last.args, byModel: true })
        : lastFacts()
    } else return lastFacts()
  }
  return lastFacts()
}

interface ModelMessage { tool: string | null; args: ToolArgs; reply: string | null }

const isObj = (v: unknown): v is Record<string, unknown> => !!v && typeof v === 'object' && !Array.isArray(v)
const text = (v: unknown) => (typeof v === 'string' && v.trim() ? v : null)

function argsOf(v: unknown): ToolArgs {
  if (isObj(v)) return v
  if (typeof v !== 'string') return {}
  try {
    const o: unknown = JSON.parse(v)
    return isObj(o) ? o : {}
  } catch { return {} }
}

/** Reads the model's JSON, forgiving code fences, extra text around it, and plain-text answers. */
export function parseModelMessage(raw: string): ModelMessage | null {
  const s = raw.trim().replace(/^```(json)?/, '').replace(/```$/, '').trim()
  const start = s.indexOf('{'), end = s.lastIndexOf('}')
  if (start < 0 || end <= start) return s ? { tool: null, args: {}, reply: s } : null
  let o: Record<string, unknown>
  try {
    o = JSON.parse(s.slice(start, end + 1)) as Record<string, unknown>
  } catch {
    // Broken JSON: take a quoted tool name if there is exactly one.
    const names = TOOL_SPECS.map((t) => t.name)
      .filter((n) => new RegExp(`"${n.replace(/(?<=[a-z])(?=[A-Z])/g, '_?')}"`, 'i').test(s))
    return names.length === 1 ? { tool: names[0], args: {}, reply: null } : null
  }
  // Other shapes models use for a call: {"tool_call": ["balances"]}, {"tool_calls": [{"tool_name": …}]}, {"function": {…}}.
  const other = o.tool_call ?? o.tool_calls ?? o.function ?? o.function_call
  const first: unknown = Array.isArray(other) ? other[0] : other
  const otherName = text(first) ?? (isObj(first) ? text(first.name) ?? text(first.tool_name) ?? text(first.tool) : null)
  if (otherName) {
    const args = isObj(first) ? first.args ?? first.arguments : undefined
    return { tool: canonicalName(otherName), args: argsOf(args ?? o.args), reply: null }
  }
  // {"tool": "x", "args": {}} and the nested {"tool": {"name": "x", "args": {}}} some models prefer.
  const call = isObj(o.tool) ? o.tool : o
  const callArgs = call.args ?? call.arguments ?? call.parameters
  const tool = text(o.tool) ?? (call !== o || callArgs !== undefined ? text(call.name) : null)
  const said = text(o.reply) ?? text(o.answer) ?? text(o.response)
  if (!tool && !said) return null
  return { tool: tool && canonicalName(tool), args: argsOf(callArgs), reply: said }
}

const NUMBER = /\d[\d,]*(?:\.\d+)?/g

/** Checks that every amount in the model's reply appears in the tool result it was given. */
export function grounded(said: string, source: string): boolean {
  const numbers = (s: string) => (asciiDigits(s).match(NUMBER) ?? []).map((n) => Number(n.replaceAll(',', '')))
  const known = new Set(numbers(source))
  // Small counts and years read naturally ("3 entries", "2026") and are low-risk.
  return numbers(said).every((n) => known.has(n) || n <= 31 || (n >= 1990 && n <= 2100))
}

/**
 * The model reads intent well but slips on details it has to work out: weekdays ("monday"), relative
 * dates, which method bKash is. Where the user's own words state one plainly, the rules' reading wins.
 */
function correctDraft(d: DraftEntry, q: string, ctx: ToolContext): DraftEntry {
  const rules = Q.parseEntry(q, ctx.book, ctx.myUid, ctx.today)
  const said = Q.date(q, ctx.today)
  // The rules know every English word for a day or a payment method, so their silence means none was given,
  // and the form's defaults apply: models fill in one anyway. In other scripts the model may have read one.
  const plain = !/[^\p{ASCII}৳]/u.test(q)
  const better = rules && rules.type === d.type && !GENERIC_CATEGORIES.has(rules.categoryId)
  return {
    ...d,
    // Models miscopy digits ("3,200" → 32000); typed digits are taken from the text. Words ("twelve hundred") stay the model's.
    amount: Q.amount(q) ?? d.amount,
    date: said && said <= ctx.today ? said : plain ? ctx.today : d.date,
    paymentMethod: Q.paymentMethod(q) ?? (plain || d.paymentMethod === 'Other' ? PAYMENT_METHODS[0] : d.paymentMethod),
    categoryId: GENERIC_CATEGORIES.has(d.categoryId) && better ? rules.categoryId : d.categoryId,
    paidBy: d.paidBy ?? rules?.paidBy ?? null,
  }
}

const draftArgs = (d: DraftEntry, ctx: ToolContext): ToolArgs => ({
  amount: d.amount, title: d.title, category: d.categoryId, type: d.type, paymentMethod: d.paymentMethod, date: d.date,
  paidBy: d.paidBy ? memberName(ctx.book, d.paidBy) : null,
})

// ---------------------------------------------------------------- without the model

/**
 * An entry or a recognised question, answered by the rules; null when the model should try.
 * Keywords only count in something phrased as a question: "spent twelve hundred on cake" mentions
 * "spent" but is an entry, which the rules can't read without digits.
 */
function confident(q: string, ctx: ToolContext): AssistantReply | null {
  if (isHowTo(q)) return null // the model explains the app better than canned text
  const d = Q.parseEntry(q, ctx.book, ctx.myUid, ctx.today)
  // No category found ("2000 for the plumber", or Bangla words): the model may know better, and correctDraft
  // still keeps the user's own digits and dates.
  if (d) return GENERIC_CATEGORIES.has(d.categoryId) ? null : byRules(q, ctx)
  // "biggest grocery bill so far" is a question too, and the model tends to answer it with a monthly total.
  const asks = Q.looksLikeQuestion(q) || /^(biggest|largest|highest|most expensive)\b/.test(Q.normalize(q))
  return asks && route(q, ctx) ? byRules(q, ctx) : null
}

function byRules(q: string, ctx: ToolContext): AssistantReply {
  const howTo = help(q)
  if (howTo && isHowTo(q)) return reply(howTo)
  const d = Q.parseEntry(q, ctx.book, ctx.myUid, ctx.today)
  if (d) {
    const args = draftArgs(d, ctx)
    const r = runTool('draftEntry', args, ctx)
    return reply(r.text, { draft: r.draft, tool: 'draftEntry', toolArgs: args })
  }
  // An entry whose amount the rules can't read ("spent twelve hundred on cake") is not a question about spending.
  if (/^((i|we) )?(just )?(spent|paid|bought|got|received|earned)\b/.test(Q.normalize(q)) && !Q.looksLikeQuestion(q)) {
    return reply(t('How much was it? Type the amount in digits, like “cake 1200”.'))
  }
  const found = route(q, ctx)
  if (found) return reply(runTool(found.tool, found.args, ctx).text, { tool: found.tool, toolArgs: found.args })
  return reply(howTo ?? t('I can tell you what you spent (“food this month?”), check budgets, show who owes whom, find entries, or add one if you type it like “lunch 350 bkash”.'))
}

const LIST_WORDS = new Set([
  'the', 'my', 'our', 'all', 'a', 'an', 'of', 'for', 'payments', 'payment', 'entry', 'entries', 'transactions', 'expenses',
  'anything', 'with', 'about', 'find', 'search', 'show', 'me',
])

/** Words that must not pick a category like "Other income". */
const GENERIC_WORDS = new Set([
  'income', 'other', 'expense', 'expenses', 'spend', 'spent', 'spending', 'earn', 'earned', 'total', 'money',
  'month', 'months', 'entries', 'entry', 'transactions', 'biggest', 'largest', 'how', 'much', 'did', 'i', 'we',
])

/** Picks a tool for a question with keywords. Used when there's no model, and to spot money questions. */
export function route(q: string, ctx: ToolContext): { tool: string; args: ToolArgs } | null {
  const p = Q.normalize(q).replace(/\b(this|the|my|our|current) books?\b/g, ' ')
  const has = (...keys: string[]) => hits(p, keys) > 0
  const month = monthIn(p, ctx)
  const catText = Q.words(p).filter((w) => !GENERIC_WORDS.has(w)).join(' ')
  const cat = catText ? Q.category(ctx.book, catText) : null
  const inMonth: ToolArgs = month ? { month } : {}
  const args: ToolArgs = cat ? { ...inMonth, category: cat.name } : inMonth

  if (has('owe', 'owes', 'settle', 'settle up')
    || (ctx.book.splitMode && has('owed', 'settled', 'balance', 'balances', 'who paid'))) return { tool: 'balances', args: {} }
  if (has('budget', 'budgets', 'left to spend', 'over budget', 'limit')) return { tool: 'budgetStatus', args: inMonth }
  if (has('trend', 'compare', 'average', 'each month', 'per month', 'every month', 'last few months', 'months', 'going up',
    'going down', 'increasing', 'decreasing', 'rising', 'over time', 'lately') && !has('months ago')) {
    const n = /(\d+) months/.exec(p)
    return { tool: 'trend', args: { ...(n && { months: Number(n[1]) }), ...(cat && { category: cat.name }) } }
  }
  if (has('biggest', 'largest', 'highest', 'most expensive', 'recent', 'latest', 'last entries', 'show entries', 'list', 'find', 'entries', 'transactions')) {
    const a: ToolArgs = { ...args }
    if (has('expense', 'expenses', 'spent', 'spending', 'purchases')) a.type = 'expense'
    // "find the netflix payments" → text "netflix"
    const rest = /\b(find|search for|search|look for)\b(.*)/.exec(p)?.[2]
    const wanted = rest ? Q.words(rest).filter((w) => !GENERIC_WORDS.has(w) && !LIST_WORDS.has(w) && !/^\d+$/.test(w)).join(' ') : ''
    if (wanted) { a.text = wanted; delete a.category }
    if (has('biggest', 'largest', 'highest', 'most expensive')) a.largest = true
    const n = /\b(\d{1,2})\b/.exec(p.replace(/\b\d{4}-\d{1,2}\b/g, ' '))
    if (n) a.limit = Number(n[1])
    return { tool: 'findEntries', args: a }
  }
  if (has('spend', 'spent', 'spending', 'expense', 'expenses', 'cost', 'earn', 'earned', 'income', 'how much', 'total', 'summary',
    'money go', 'money went', 'where did')) return { tool: 'spending', args }
  return null
}

/** A month named in the question, if any. "May" only counts with "in" or similar before it, or a year after it. */
function monthIn(p: string, ctx: ToolContext): string | null {
  const phrase = /\b(last|previous|this|current) month\b/.exec(p) ?? /\b(\d+) months? ago\b/.exec(p) ?? /\b\d{4}-\d{1,2}\b/.exec(p)
  if (phrase) return Q.month(phrase[0], ctx.today)
  const ws = Q.words(p)
  for (const [i, w] of ws.entries()) {
    const next = ws[i + 1] ?? ''
    if (w === 'may' && !['in', 'of', 'for', 'during'].includes(ws[i - 1]) && !/^\d+$/.test(next)) continue
    const m = Q.month(/^20\d\d$/.test(next) ? `${w} ${next}` : w, ctx.today)
    if (m) return m
  }
  return null
}
