// Mirrors app/.../assistant/Briefing.kt: everything the model knows about the app. It has no other
// knowledge of this project; the user's data only ever arrives through tool results.
import { TOOL_SPECS, type ToolContext, type ToolResult } from './assistantTools'
import { dateOf } from './dates'
import { t } from './i18n'
import { PAYMENT_METHODS, bookAccess, canAdd, categories, people } from './models'
import { normalize, words } from './quickEntry'
import { ROLES } from './roles'

/** The assistant's name in the app. "Hisab" is Bangla for keeping accounts. */
export const ASSISTANT_NAME = 'Hisab'

/** How-to answers, written from the web app's real menus. Also used as-is when there's no model. */
export const HELP: [string[], string][] = [
  [['add', 'new expense', 'new entry', 'log', 'record expense', 'income'],
    'Press Add transaction (or N on the keyboard), enter the amount, pick a category and press Save. Switch to Income at the top for money coming in. You can also just tell me, like “lunch 350 bkash”.'],
  [['edit', 'change', 'delete', 'remove', 'undo', 'mistake'],
    'Open the entry from Home or Activity to edit it. Delete is on that screen too, and the message afterwards has Undo.'],
  [['invite', 'share', 'partner', 'spouse', 'family', 'join', 'code', 'member', 'someone'],
    'Go to More → Share & members. Invite someone by email, or give them the 6-character invite code; they enter it with “Join with invite code”. Everyone in a book sees entries instantly.'],
  [['role', 'permission', 'viewer', 'admin', 'contributor', 'owner', "can't", 'cannot', 'not allowed'],
    'Each person in a book has a role: Owner and Admin can do everything; Member can add, edit and delete any entry; Contributor can add and change only their own; Viewer can only look. Owners and admins change roles in More → Share & members.'],
  [['budget', 'limit', 'overspend'],
    "Set a monthly budget and per-category limits in More → Budgets. You'll get an alert at 80% and 100% if Budget alerts are on."],
  [['recurring', 'repeat', 'subscription', 'rent', 'salary every', 'monthly bill'],
    'More → Recurring adds rent, bills, salary or subscriptions automatically on their schedule.'],
  [['category', 'categories'], 'More → Categories lets you create your own categories with an icon and colour.'],
  [['split', 'trip', 'owe', 'settle', 'flatmate', 'guest', 'who paid'],
    "Turn on Split expenses in More (good for trips and flatmates). Each expense then records who paid and how it's split; Balances shows who owes whom, and Settle up records a payment back."],
  [['task', 'tasks', 'to-do', 'todo'], 'Tasks, in the menu and in More, holds to-dos that everyone in the book can see, with due dates and owners.'],
  [['export', 'csv', 'excel', 'sheets', 'backup', 'download'],
    'More → Export everything (CSV) downloads a spreadsheet of your entries that opens in Excel or Google Sheets.'],
  [['lock', 'fingerprint', 'pin', 'security', 'biometric'],
    'Fingerprint lock is only in the Android app, under Security in More. In a browser, sign out from More when you share the computer.'],
  [['notification', 'reminder', 'alert'],
    'More → Notifications has alerts for new entries by others, budgets and recurring entries. Daily reminders are in the Android app.'],
  [['theme', 'color', 'colour', 'dark', 'palette', 'appearance'], 'Change the colour palette and dark mode under Appearance in More.'],
  [['book', 'switch', 'create book', 'new book'],
    'A book is a shared sheet, like “Home” or “Sylhet trip”. Click the book name at the top of Home to switch books or create a new one.'],
  [['insight', 'chart', 'stats', 'report'], 'Insights shows spending by category and payment method, and how the last 6 months compare.'],
  [['currency', 'taka', 'dollar'], 'Each book has its own currency, set when you create or edit the book.'],
  [['offline', 'sync', 'internet'], "Entries save offline and sync to everyone in the book when you're back online."],
  [['ai', 'assistant', 'model', 'private', 'privacy'],
    'I run entirely in this browser: your questions and data are not sent to an AI service. I can answer questions about your books, prepare entries from a sentence, and explain the app.'],
]

const HOW_TO = /^(how (do|can|should|would) (i|we|you)|how to|where (do|can|is|are)|can i|can we|is there a way|what is an?|what's an?|what does|what can|explain|help)\b/

/** "How do I…", "where is…", "can I…": a question about using the app rather than about the numbers. */
export const isHowTo = (question: string) => HOW_TO.test(normalize(question))

/** How many of `keys` appear in the text: phrases anywhere, single words as whole words. */
export function hits(text: string, keys: string[]): number {
  const p = normalize(text)
  const ws = new Set(words(p))
  return keys.filter((k) => (/[^a-z]/.test(k) ? p.includes(k) : ws.has(k))).length
}

/** The best matching how-to answer, or null. */
export function help(question: string): string | null {
  let best: string | null = null
  let most = 0
  for (const [keys, answer] of HELP) {
    const n = hits(question, keys)
    if (n > most) { most = n; best = answer }
  }
  return best && t(best)
}

/** The model's instructions: who it is, the app, this book, the tools and the reply format. */
export function systemPrompt(ctx: ToolContext): string {
  const b = ctx.book
  const adds = [canAdd(b, ctx.myUid, 'expense') && 'expenses', canAdd(b, ctx.myUid, 'income') && 'income'].filter(Boolean)
  const names = (income: boolean) => categories(b).filter((c) => c.forIncome === income).map((c) => c.name).join(', ')
  const who = people(b).map((p) => (p.id === ctx.myUid ? `${p.name} (me)` : p.name)).join(', ')
  const today = dateOf(ctx.today)
  const part = (o: Intl.DateTimeFormatOptions) => today.toLocaleDateString('en-GB', o)
  const tools = TOOL_SPECS.map((t) => {
    const ps = t.params.map((p) => `${p.name} (${p.type}${p.required ? ', required' : ''}): ${p.description}`).join('; ')
    return `- ${t.name}: ${t.description} Arguments: ${ps || 'no arguments'}`
  }).join('\n')
  return `You are ${ASSISTANT_NAME}, the assistant inside Expense Tracker, a shared expense tracking app. You run in the user's browser, on their own computer.
You do three things: answer questions about the user's money using tools, prepare new entries from what they type, and explain how to use the app.

Today is ${part({ weekday: 'long' })} ${part({ day: 'numeric' })} ${part({ month: 'long' })} ${part({ year: 'numeric' })}.
Open book: ${b.name}. Currency: ${b.currency}. ${b.splitMode ? 'It is a split book: expenses record who paid and balances show who owes whom.' : 'It is a regular shared book.'}
People: ${who}.
The user's role: ${ROLES[bookAccess(b, ctx.myUid).role].label}. ${adds.length ? `They can add ${adds.join(' and ')}.` : "They can't add entries."}
Expense categories: ${names(false)}.
Income categories: ${names(true)}.
Payment methods: ${PAYMENT_METHODS.join(', ')} (bKash, Nagad and Rocket are Mobile banking).

How the app works:
${HELP.map(([, answer]) => `- ${answer}`).join('\n')}

Tools:
${tools}

Rules:
- Reply with exactly one JSON object and nothing else.
- To use a tool: {"tool": "<name>", "args": {...}}
- To answer: {"reply": "<your answer>"}
- Never make up amounts, dates or names. For any question about the user's money, call a tool first.
- When the user mentions an amount they spent or earned, call draftEntry straight away with your best guess for every field. Don't ask follow-up questions: it saves nothing, and the user reviews it.
- Pass dates and months in the user's own words; never work them out yourself.
- Keep replies short: one to three sentences, plain words, the same language the user wrote in.
- Write plain text without emoji or markdown.
- If a question is not about this app or the user's money, say briefly that you can only help with Expense Tracker.`
}

/** The message that hands a tool's result back to the model. */
export const toolResultMessage = (tool: string, result: ToolResult) =>
  `Result of ${tool}: ${JSON.stringify(result.data)}\n` +
  'Now answer the user\'s question with {"reply": "..."}. Use only the facts in this result; copy amounts exactly as written.'

/**
 * An entry the rules recognised but couldn't categorise, mostly because it isn't in English. Said plainly,
 * because on its own the model asks the user whether to add it.
 */
export const entryMessage = (q: string) =>
  `${q}\n(This is a new entry. Call draftEntry now, without asking anything. Pick the closest category from the list, ` +
  'and "Other" only if none fits. Keep the title in the user\'s language, and write everything else in English. Include date, paymentMethod and paidBy only if the message states them; most messages don\'t.)'
