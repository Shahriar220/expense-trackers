// The Android assistant's test set and unit cases (AssistantTest, EvalSet), run against the web port.
import { describe, expect, it } from 'vitest'
import evalText from '../../../app/src/test/resources/assistant-eval.json?raw'
import hardText from '../../../app/src/test/resources/assistant-eval-hard.json?raw'
import { ask, grounded, parseModelMessage, type AssistantReply, type LlmEngine, type Turn } from './assistant'
import { systemPrompt } from './assistantBriefing'
import { TOOL_SPECS, runTool, type ToolContext } from './assistantTools'
import { parseBook, type Transaction, type TxType } from './models'
import * as Q from './quickEntry'
import { accessOf } from './roles'

const today = '2026-12-12'
const people = { a: { name: 'Ahmed' }, b: { name: 'Bina' } }
const home = {
  ...parseBook('home', {
    name: 'Home', currency: 'BDT', ownerId: 'a', memberIds: ['a', 'b'], members: people,
    monthlyBudget: 40000, categoryBudgets: { food: 8000, groceries: 10000 },
  }),
  roles: { b: accessOf('member') },
}
const trip = { ...home, id: 'trip', name: 'Sylhet trip', monthlyBudget: 0, categoryBudgets: {}, splitMode: true, guests: { g_rahim: 'Rahim' } }

let n = 0
const tx = (date: string, amount: number, categoryId: string, title = '', type: TxType = 'expense', paidBy = 'a'): Transaction => ({
  id: `t${n}`, type, amount, title, categoryId, note: '', paymentMethod: 'Cash', date, paidBy, createdBy: paidBy,
  createdByName: '', createdAtMillis: n++, recurringId: null, splitType: 'equal', splits: {},
})
const homeTxs = [
  tx('2026-09-01', 85000, 'salary', 'Salary', 'income'), tx('2026-09-03', 25000, 'rent', 'Rent'),
  tx('2026-09-10', 7200, 'groceries', 'Monthly bazar'), tx('2026-09-18', 3100, 'food', 'Dinner out', 'expense', 'b'),
  tx('2026-10-01', 85000, 'salary', 'Salary', 'income'), tx('2026-10-03', 25000, 'rent', 'Rent'),
  tx('2026-10-09', 8400, 'groceries', 'Monthly bazar'), tx('2026-10-15', 1100, 'entertainment', 'Netflix'),
  tx('2026-10-21', 2600, 'transport', 'Uber rides'),
  tx('2026-11-01', 85000, 'salary', 'Salary', 'income'), tx('2026-11-03', 25000, 'rent', 'Rent'),
  tx('2026-11-08', 9900, 'groceries', 'Monthly bazar', 'expense', 'b'), tx('2026-11-12', 4200, 'food', 'Birthday dinner'),
  tx('2026-11-15', 1100, 'entertainment', 'Netflix'), tx('2026-11-20', 3400, 'transport', 'Fuel'),
  tx('2026-11-27', 2400, 'bills', 'Electricity'),
  tx('2026-12-01', 85000, 'salary', 'Salary', 'income'), tx('2026-12-03', 25000, 'rent', 'Rent'),
  tx('2026-12-05', 6100, 'groceries', 'Monthly bazar', 'expense', 'b'), tx('2026-12-07', 5300, 'food', 'Lunches'),
  tx('2026-12-09', 3800, 'shopping', 'Winter jacket'), tx('2026-12-10', 1100, 'entertainment', 'Netflix'),
  tx('2026-12-11', 950, 'transport', 'Pathao'),
]
const tripTxs = [
  tx('2026-12-05', 9000, 'travel', 'Hotel'), tx('2026-12-05', 2400, 'food', 'Dinner', 'expense', 'b'),
  tx('2026-12-06', 1800, 'transport', 'Microbus', 'expense', 'g_rahim'), tx('2026-12-06', 1500, 'food', 'Tea garden lunch'),
]
const context = (book = 'home', myUid = 'a'): ToolContext =>
  (book === 'trip' ? { book: trip, txs: tripTxs, myUid, today } : { book: home, txs: homeTxs, myUid, today })

/** A model that replies with the next scripted line and records what it was sent. */
function scripted(...lines: string[]) {
  const seen: Turn[][] = []
  const engine: LlmEngine = {
    generate: async (_system, turns) => {
      seen.push([...turns])
      const next = lines.shift()
      if (next === undefined) throw new Error('no more scripted replies')
      return next
    },
  }
  return { engine, seen }
}
const say = (o: unknown) => JSON.stringify(o)

// ---------------------------------------------------------------- the shared test set

interface Case { book: string; q: string; draft?: Record<string, unknown>; tool?: { name: string; args: Record<string, unknown> }; help?: string; none?: boolean }
const load = (s: string) => (JSON.parse(s) as { cases: Case[] }).cases

/** Null when the reply passes the case; otherwise what went wrong. */
function check(c: Case, r: AssistantReply): string | null {
  if (c.draft) {
    if (!r.draft) return `no draft (said: ${r.text})`
    const d = r.draft as unknown as Record<string, unknown>
    return Object.entries(c.draft).filter(([k, v]) => d[k] !== v).map(([k]) => `${k} ${String(d[k])}`).join(', ') || null
  }
  if (c.tool) {
    if (r.tool !== c.tool.name) return `tool ${r.tool} (said: ${r.text})`
    return Object.entries(c.tool.args).filter(([k, v]) => {
      const got = r.toolArgs[k]
      if (k === 'month') return Q.month(String(got), today) !== v
      if (k === 'category') return Q.category(home, String(got))?.id !== v
      return got !== v
    }).map(([k]) => `${k}=${String(r.toolArgs[k])}`).join(', ') || null
  }
  if (c.help) return r.draft || r.tool ? `used ${r.tool} instead of help` : r.text.includes(c.help) ? null : `help said: ${r.text}`
  return r.draft || r.tool ? `should have declined, used ${r.tool}` : null
}

const failures = async (cases: Case[]) =>
  (await Promise.all(cases.map(async (c) => [c.q, check(c, await ask(null, c.q, [], context(c.book)))])))
    .filter(([, why]) => why).map(([q, why]) => `“${q}”: ${why}`)

describe('the shared test set, answered by the rules', () => {
  it('passes every case the rules were tuned on', async () => {
    expect(await failures(load(evalText))).toEqual([])
  })
  it('asks for digits instead of answering an entry with a total', async () => {
    const r = await ask(null, 'spent twelve hundred on a birthday cake', [], context())
    expect(r).toMatchObject({ draft: null, tool: null })
    expect(r.text).toContain('digits')
  })
  it('is not worse than expected on phrasings it was not tuned on', async () => {
    // The model exists for these. The bar only catches a port that got worse.
    const cases = load(hardText)
    const bad = await failures(cases)
    expect(cases.length - bad.length, bad.join('\n')).toBeGreaterThanOrEqual(8)
  })
})

describe('tools', () => {
  it('sums a category in a month, with its budget', () => {
    const r = runTool('spending', { month: 'november', category: 'food' }, context())
    expect(r.text).toBe('You spent on Food & Dining ৳4,200 in November 2026 across 1 entry. Its budget is ৳8,000, so ৳3,800 is left.')
  })
  it('reports the budget', () => {
    expect(runTool('budgetStatus', {}, context()).text).toContain('2,250 over')
  })
  it('says something when only category budgets exist and none is close', () => {
    const ctx = { ...context(), book: { ...home, monthlyBudget: 0, categoryBudgets: { food: 80000 } } }
    expect(runTool('budgetStatus', {}, ctx).text).toContain('on track')
  })
  it('settles up a split book', () => {
    const r = runTool('balances', {}, context('trip'))
    expect(r.text).toBe('The group owes you ৳5,600. To settle: Rahim pays you ৳3,100; Bina pays you ৳2,500.')
    expect(runTool('balances', {}, context('trip', 'b')).text).toContain('You pay Ahmed ৳2,500')
  })
  it('finds the largest entries', () => {
    const r = runTool('findEntries', { largest: true, limit: 2, month: 'this month' }, context())
    expect(r.text.split('\n').slice(0, 2)).toEqual(['6 expenses in December 2026, the largest 2:', '• 3 Dec, Rent: ৳25,000'])
  })
  it('compares months', () => {
    const r = runTool('trend', { months: 3 }, context())
    expect(r.text).toContain('Highest: Nov (৳46,000); lowest: Oct (৳37,100)')
  })
  it('fails softly', () => {
    expect(runTool('deleteEverything', {}, context()).failed).toBe(true)
    expect(runTool('draftEntry', { amount: 'lots' }, context()).failed).toBe(true)
    expect(runTool('spending', { category: 'zzz' }, context()).failed).toBe(true)
    const r = runTool('spending', { month: 'last 6 months' }, context())
    expect(r.failed && r.text).toContain('last 6 months')
  })
  it('respects roles', async () => {
    const ctx = { ...context(), myUid: 'b', book: { ...home, roles: { b: accessOf('viewer') } } }
    const r = await ask(null, 'lunch 350', [], ctx)
    expect(r.draft).toBeNull()
    expect(r.text).toContain('Viewer')
    expect((await ask(null, 'how much did I spend this month?', [], ctx)).tool).toBe('spending')
  })
})

describe('with a scripted model', () => {
  const food = say({ tool: 'spending', args: { month: 'november', category: 'food' } })

  it('calls a tool, then phrases its result', async () => {
    const { engine, seen } = scripted(food, say({ reply: 'You spent ৳4,200 on food in November.' }))
    const r = await ask(engine, 'food in nov?', [], context())
    expect(r).toMatchObject({ text: 'You spent ৳4,200 on food in November.', byModel: true, tool: 'spending' })
    expect(seen[1].at(-1)?.text).toMatch(/^Result of spending/)
  })
  it('replaces made-up numbers with the tool text', async () => {
    const r = await ask(scripted(food, say({ reply: 'You spent ৳9,999 on food.' })).engine, 'food in nov?', [], context())
    expect(r.text).toContain('4,200')
    expect(r.text).not.toContain('9,999')
  })
  it('drafts from words the rules cannot read', async () => {
    const { engine, seen } = scripted('```json\n' + say({ tool: 'draftEntry', args: { amount: 1200, title: 'birthday cake', category: 'food', paymentMethod: 'bkash', date: 'yesterday' } }) + '\n```')
    const r = await ask(engine, 'spent twelve hundred on a birthday cake with bkash yesterday', [], context())
    expect(r.draft).toEqual({ type: 'expense', amount: 1200, title: 'Birthday cake', categoryId: 'food', paymentMethod: 'Mobile banking', date: '2026-12-11', paidBy: null })
    expect(r.byModel).toBe(true)
    expect(seen).toHaveLength(1)
  })
  it("corrects the model with the user's own digits, date and method", async () => {
    const { engine } = scripted(say({ tool: { name: 'draft_Entry', args: { amount: 32000, category: 'Shopping', date: 'today' } } }))
    const r = await ask(engine, 'can you put down shoes for 3,200 on 5 dec by card', [], context())
    expect(r.draft).toMatchObject({ amount: 3200, date: '2026-12-05', paymentMethod: 'Card', categoryId: 'shopping' })
  })
  it('asks the model when the rules find no category, but keeps the typed amount and ignores an invented method', async () => {
    const { engine } = scripted(say({ tool: 'draftEntry', args: { amount: 200, title: 'Plumber', category: 'Rent & Home', paymentMethod: 'Card' } }))
    const r = await ask(engine, 'add 2000 for the plumber', [], context())
    expect(r.draft).toMatchObject({ amount: 2000, categoryId: 'rent', paymentMethod: 'Cash' })
    expect((await ask(scripted().engine, 'biggest grocery bill so far', [], context())).tool).toBe('findEntries')
  })
  it('keeps the day and bKash from a Bangla entry when the model drops them', async () => {
    const { engine } = scripted(say({ tool: 'draftEntry', args: { amount: 80, title: 'রিকশা ভাড়া', category: 'Transport' } }))
    const r = await ask(engine, 'গতকাল রিকশা ভাড়া ৮০ টাকা বিকাশ', [], context())
    expect(r.draft).toMatchObject({ amount: 80, categoryId: 'transport', date: '2026-12-11', paymentMethod: 'Mobile banking' })
  })
  it('understands other tool-call shapes', () => {
    for (const line of [
      '{"tool_call": ["balances"], "args": {}}',
      '{"tool_calls": [{"tool_name": "balances", "args": {}}], "response": "x"}',
      '{"tool_call": ["balances"], "args": {}}, {"reply": "checking"}',
    ]) expect(parseModelMessage(line)?.tool, line).toBe('balances')
  })
  it('falls back to the rules on garbage, errors and answers without a tool', async () => {
    const bad: LlmEngine = { generate: async () => { throw new Error('device lost') } }
    expect((await ask(bad, 'how do I set a budget?', [], context())).text).toContain('More → Budgets')
    expect(await ask(scripted('{not json at all').engine, 'tell me the total', [], context())).toMatchObject({ tool: 'spending', byModel: false })
    const r = await ask(scripted(say({ reply: 'About ৳1,000.' })).engine, 'total for december please', [], context())
    expect(r.tool).toBe('spending')
    expect(r.text).not.toContain('1,000.')
  })
  it('keeps help answers, and never calls the model for what the rules know', async () => {
    const help = scripted(say({ reply: 'Open More → Share & members and send an invite.' }))
    expect((await ask(help.engine, 'how do I invite my wife?', [], context())).byModel).toBe(true)
    const none = scripted()
    expect((await ask(none.engine, 'uber 220 bkash', [], context())).draft?.categoryId).toBe('transport')
    expect((await ask(none.engine, 'am I over budget?', [], context())).tool).toBe('budgetStatus')
    expect(none.seen).toHaveLength(0)
  })
  it('accepts only numbers the tool gave', () => {
    expect(grounded('You spent ৳4,200 across 3 entries in 2026.', 'total ৳4,200')).toBe(true)
    expect(grounded('You spent ৳4,250.', 'total ৳4,200')).toBe(false)
  })
  it('describes the book, role and tools in the system prompt', () => {
    const p = systemPrompt(context('trip', 'b'))
    for (const s of ['Sylhet trip', 'split book', 'Bina (me)', 'Rahim', 'Saturday 12 December 2026', ...TOOL_SPECS.map((t) => `- ${t.name}:`)]) expect(p).toContain(s)
  })
})
