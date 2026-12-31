// Mirrors app/.../assistant/Resolve.kt and QuickEntry.kt: turns "lunch 350 bkash yesterday", typed or
// spoken, into a draft entry with plain rules. No AI model and no network. Keep the two in step.
import quickWords from '../../../i18n/quick-words.json'
import { OTHER, INCOME_CATEGORIES, categoryName, type Category } from './categories'
import { addDays, addMonths, dateOf, monthOf } from './dates'
import { plainNumber } from './format'
import { asciiDigits } from './i18n'
import { PAYMENT_METHODS, categories, people, type Book, type TxType } from './models'

/** A proposed entry. The user always confirms it in the normal Add form. */
export interface DraftEntry {
  type: TxType
  amount: number
  title: string
  categoryId: string
  paymentMethod: string
  date: string
  /** Who paid, for split books. Null means "me". */
  paidBy: string | null
}

// ---------------------------------------------------------------- loose words → the app's own values

/** Extra words people use for each built-in category. Category names and ids match too. */
const KEYWORDS: Record<string, string[]> = {
  food: ['food', 'lunch', 'dinner', 'breakfast', 'restaurant', 'cafe', 'coffee', 'tea', 'snack', 'snacks',
    'pizza', 'burger', 'biryani', 'meal', 'eat', 'eating', 'foodpanda', 'takeaway'],
  groceries: ['grocery', 'groceries', 'bazar', 'bazaar', 'market', 'supermarket', 'vegetables', 'veg',
    'rice', 'fish', 'meat', 'chicken', 'milk', 'eggs', 'fruit', 'fruits', 'chaldal', 'shwapno'],
  transport: ['transport', 'uber', 'pathao', 'rickshaw', 'cng', 'bus', 'taxi', 'cab', 'fuel', 'petrol',
    'diesel', 'octane', 'ride', 'train', 'metro', 'parking', 'toll'],
  bills: ['bill', 'bills', 'electricity', 'electric', 'gas', 'water', 'internet', 'wifi', 'broadband',
    'phone', 'mobile', 'recharge', 'utility', 'utilities', 'dish'],
  rent: ['rent', 'house', 'flat', 'apartment', 'maintenance', 'repair', 'furniture'],
  shopping: ['shopping', 'clothes', 'clothing', 'shoes', 'shirt', 'dress', 'daraz', 'amazon', 'electronics',
    'gadget', 'shop'],
  health: ['health', 'medicine', 'medicines', 'doctor', 'pharmacy', 'hospital', 'clinic', 'test', 'dentist', 'gym'],
  education: ['education', 'school', 'tuition', 'college', 'university', 'course', 'books', 'book', 'fees', 'exam'],
  entertainment: ['entertainment', 'movie', 'movies', 'cinema', 'netflix', 'spotify', 'game', 'games', 'concert', 'youtube'],
  travel: ['travel', 'trip', 'hotel', 'flight', 'airline', 'tour', 'resort', 'visa', 'ticket',
    "cox's bazar", 'coxs bazar', 'sylhet', 'bandarban', 'sajek', 'saint martin', 'kuakata'],
  kids: ['kids', 'kid', 'child', 'children', 'baby', 'toys', 'toy', 'diaper', 'diapers'],
  gifts: ['gift', 'gifts', 'donation', 'charity', 'zakat', 'sadaqah', 'present'],
  personal: ['personal', 'salon', 'haircut', 'parlour', 'parlor', 'cosmetics', 'spa', 'grooming'],
  salary: ['salary', 'paycheck', 'wage', 'wages', 'payroll'],
  business: ['business', 'sale', 'sales', 'client', 'freelance', 'invoice', 'profit'],
  investment: ['investment', 'dividend', 'interest', 'stocks', 'shares', 'fdr', 'savings'],
  gift_in: ['gift received', 'received gift', 'eid salami', 'salami'],
}

const INCOME_WORDS = /\b(salary|income|received|receive|got paid|earned|earn|credited|refund|bonus|dividend|interest|freelance|invoice paid|sold)\b/

/** Lower case, single spaces, and digits of any script as ASCII digits. */
export const normalize = (text: string) =>
  asciiDigits(text).toLowerCase().replace(/\s+/g, ' ').trim()

/** \p{M} keeps Bangla vowel signs attached to their letters. */
export const words = (text: string) => normalize(text).split(/[^\p{L}\p{M}\p{N}_]+/u).filter(Boolean)

// ---------------------------------------------------------------- words in the app's other languages (i18n/quick-words.json)

/**
 * One spelling for words people write in several ways: no accents or Arabic vowel marks, one form of alef,
 * ة as ه, and composed or decomposed Bangla and Hindi letters alike.
 */
export const fold = (text: string) => normalize(text).normalize('NFD').replace(/[\u0300-\u036f\u064b-\u0655\u0670\u0640\u200c\u200d]/g, '')
  .replace(/[أإآٱ]/g, 'ا').replaceAll('ى', 'ي').replaceAll('ة', 'ه').normalize('NFC')

const foldAll = (list: string[]) => list.map(fold)
const TODAY = foldAll(quickWords.today), YESTERDAY = foldAll(quickWords.yesterday), DAY_BEFORE = foldAll(quickWords.dayBeforeYesterday)
const INCOME = foldAll(quickWords.income), QUESTION = foldAll(quickWords.question)
const THOUSAND = foldAll(quickWords.thousand), LAKH = foldAll(quickWords.lakh), CURRENCY = foldAll(quickWords.currency)
const PAYMENTS = Object.entries(quickWords.payments).map(([method, keys]): [string, string[]] => [method, foldAll(keys)])
const LOCAL_KEYWORDS: Record<string, string[]> =
  Object.fromEntries(Object.entries(quickWords.categories).map(([id, keys]) => [id, foldAll(keys)]))

const ARABIC_PREFIX = /^(?:وال|بال|لل|ال|ب|ل|و)(?=.{3})/
const LATIN = /^[a-z]/

/**
 * How well a sentence contains a keyword: 2 for a phrase, 1 for the word itself, a half for the word with an
 * ending ("বাজারে" for "বাজার") and 0 when it doesn't. `text` is folded, `ws` are its words.
 */
function matchWord(text: string, ws: string[], key: string): number {
  if (key.includes(' ')) return ` ${text} `.includes(` ${key} `) ? 2 : 0
  let best = 0
  for (const w of ws) {
    if (w === key || w.replace(ARABIC_PREFIX, '') === key) return 1
    const extra = w.length - key.length
    if (key.length >= 3 && extra > 0 && w.startsWith(key) && (LATIN.test(key) ? /^e?s$/.test(w.slice(key.length)) : extra <= 3)) best = 0.5
  }
  return best
}
const says = (text: string, keys: string[]) => {
  const f = fold(text), ws = words(f)
  return keys.some((k) => matchWord(f, ws, k) >= 1)
}

/** Finds a category by id, name or keyword, limited to the type's categories when given. */
export function category(book: Book, phrase: string | null | undefined, type?: TxType | null): Category | null {
  if (!phrase?.trim()) return null
  const p = normalize(phrase)
  const pool = categories(book).filter((c) => !type || type === 'settlement' || c.forIncome === (type === 'income'))
  const named = pool.find((c) => c.id === p || normalize(c.name) === p || normalize(categoryName(c)) === p)
    ?? pool.find((c) => normalize(c.name).startsWith(p) || p.startsWith(normalize(c.name)))
  if (named) return named
  const ws = new Set(words(p))
  // Custom categories by any word of their name, e.g. "Petrol" for "Car & Petrol".
  const custom = pool.find((c) => c.custom && words(c.name).some((w) => w.length > 2 && ws.has(w)))
  if (custom) return custom
  // The category with the most keyword hits wins; a phrase ("cox's bazar") outweighs a word ("bazar").
  let best: Category | null = null
  let bestScore = 0
  const folded = fold(p), foldedWords = words(folded)
  for (const [id, keys] of Object.entries(KEYWORDS)) {
    const c = pool.find((x) => x.id === id)
    if (!c) continue
    const score = keys.reduce((sum, k) => sum + (k.includes(' ') ? (p.includes(k) ? 2 : 0) : ws.has(k) ? 1 : 0), 0)
      + (LOCAL_KEYWORDS[id] ?? []).reduce((sum, k) => sum + matchWord(folded, foldedWords, k), 0)
    if (score > bestScore) { best = c; bestScore = score }
  }
  if (best) return best
  // A plural or near form of a category name word ("shoe" vs "shoes").
  return pool.find((c) => words(c.name).some((w) => w.length > 3
    && [...ws].some((x) => x.length > 3 && (w.startsWith(x) || x.startsWith(w))))) ?? null
}

export const looksLikeIncome = (text: string) => INCOME_WORDS.test(normalize(text)) || says(text, INCOME)

/** Maps bKash, Nagad, card, bank transfer… onto the app's payment methods. */
export function paymentMethod(phrase: string | null | undefined): string | null {
  if (!phrase?.trim()) return null
  const p = normalize(phrase)
  const exact = PAYMENT_METHODS.find((m) => m.toLowerCase() === p)
  if (exact) return exact
  if (/bkash|বিকাশ|nagad|rocket|রকেট|upay|mobile banking|mobile money|mfs/.test(p)) return 'Mobile banking'
  if (/\b(card|visa|mastercard|amex|debit|credit)\b/.test(p)) return 'Card'
  if (/\b(bank|transfer|cheque|check|npsb|beftn)\b/.test(p)) return 'Bank'
  if (/\bcash\b/.test(p)) return 'Cash'
  return PAYMENTS.find(([, keys]) => says(p, keys))?.[0] ?? null
}

/** Finds a member or guest by (part of) their name; "me"/"i" is myUid. */
export function person(book: Book, phrase: string | null | undefined, myUid: string | null): string | null {
  if (!phrase?.trim()) return null
  const p = normalize(phrase)
  if (['me', 'i', 'myself', 'my', 'mine', 'you'].includes(p)) return myUid
  const all = people(book)
  const hit = all.find((x) => normalize(x.name) === p)
    ?? all.find((x) => words(x.name).some((w) => w === p || (p.length > 2 && w.startsWith(p))))
  return hit?.id ?? null
}

const MONTH_NAMES = ['january', 'february', 'march', 'april', 'may', 'june', 'july', 'august', 'september',
  'october', 'november', 'december']
const MONTHS = new Map<string, number>([
  ...MONTH_NAMES.flatMap((m, i): [string, number][] => [[m, i + 1], [m.slice(0, 3), i + 1]]),
  ['sept', 9],
])
const MONTH_RE = [...MONTHS.keys()].join('|')
/** Monday first, like java.time. */
const DAYS = ['monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday', 'sunday']

const pad = (n: number) => String(n).padStart(2, '0')
const int = (s: string | undefined) => (s && /^\d+$/.test(s) ? Number(s) : null)

/** The ISO date, or null for days that don't exist (31 June). */
function makeDate(y: number, m: number, d: number): string | null {
  if (m < 1 || m > 12 || d < 1 || d > new Date(y, m, 0).getDate()) return null
  return `${y}-${pad(m)}-${pad(d)}`
}

/** "this month", "last month", "november", "nov 2025", "2026-11" → "YYYY-MM". */
export function month(phrase: string | null | undefined, today: string): string | null {
  if (!phrase?.trim()) return null
  const p = normalize(phrase)
  const now = monthOf(today)
  const iso = /^(\d{4})-(\d{1,2})$/.exec(p)
  if (iso) return Number(iso[2]) >= 1 && Number(iso[2]) <= 12 ? `${iso[1]}-${pad(Number(iso[2]))}` : null
  if (['this', 'this month', 'current', 'current month', 'now', 'month'].includes(p)) return now
  if (['last', 'last month', 'previous month', 'prev month'].includes(p)) return addMonths(now, -1)
  const ago = /(\d+) months? ago/.exec(p)
  if (ago) return addMonths(now, -Number(ago[1]))
  const ws = words(p)
  const name = ws.find((w) => MONTHS.has(w))
  if (!name) return null
  const year = ws.map(int).find((n) => n !== null && n >= 2000 && n <= 2100) ?? null
  // A bare month name means its most recent occurrence: "november" in December 2026 is November 2026.
  const ym = `${year ?? today.slice(0, 4)}-${pad(MONTHS.get(name)!)}`
  return year === null && ym > now ? addMonths(ym, -12) : ym
}

/** "today", "yesterday", "on monday", "5 dec", "dec 5", "5/12", "2026-12-05" → "YYYY-MM-DD". */
export function date(phrase: string | null | undefined, today: string): string | null {
  if (!phrase?.trim()) return null
  const p = normalize(phrase)
  const thisYear = Number(today.slice(0, 4))
  const iso = /\b(\d{4})-(\d{1,2})-(\d{1,2})\b/.exec(p)
  if (iso) return makeDate(Number(iso[1]), Number(iso[2]), Number(iso[3]))
  if (p.includes('day before yesterday')) return addDays(today, -2)
  if (says(p, DAY_BEFORE)) return addDays(today, -2)
  if (/\byesterday\b/.test(p) || says(p, YESTERDAY)) return addDays(today, -1)
  if (/\b(today|tonight|this morning|now)\b/.test(p) || says(p, TODAY)) return today
  const ago = /(\d+) days? ago/.exec(p)
  if (ago) return addDays(today, -Number(ago[1]))
  for (const [i, name] of DAYS.entries()) {
    const short = name.slice(0, 3)
    if (!new RegExp(`\\b(${name}|${short})\\b`).test(p)) continue
    let x = p.includes(`last ${name}`) || p.includes(`last ${short}`) ? addDays(today, -1) : today
    while ((dateOf(x).getDay() + 6) % 7 !== i) x = addDays(x, -1)
    return x
  }
  // "5 dec", "dec 5", "5th december"
  const ws = words(p)
  const mi = ws.findIndex((w) => MONTHS.has(w))
  if (mi >= 0) {
    const dayOf = (w: string | undefined) => int(w?.replace(/(st|nd|rd|th)$/, ''))
    const day = dayOf(ws[mi - 1]) ?? dayOf(ws[mi + 1])
    if (day !== null) return notAfter(MONTHS.get(ws[mi])!, day, thisYear, today)
  }
  // "5/12" is day/month, the way dates are written in Bangladesh.
  const slash = /\b(\d{1,2})\/(\d{1,2})(?:\/(\d{2,4}))?\b/.exec(p)
  if (slash) {
    const [, d, m, y] = slash
    if (!y) return notAfter(Number(m), Number(d), thisYear, today)
    return makeDate(Number(y) < 100 ? 2000 + Number(y) : Number(y), Number(m), Number(d))
  }
  return null
}

/** The date in this year, or last year's when that would be in the future. */
function notAfter(m: number, d: number, year: number, today: string): string | null {
  const x = makeDate(year, m, d)
  return x && x > today ? makeDate(year - 1, m, d) : x
}

const MULTIPLIERS: Record<string, number> = {
  k: 1e3, thousand: 1e3, lakh: 1e5, lac: 1e5, lakhs: 1e5, m: 1e6, million: 1e6,
  ...Object.fromEntries([...THOUSAND.map((w) => [w, 1e3]), ...LAKH.map((w) => [w, 1e5])]),
}
/** Longest first, so "lakhs" isn't read as "lakh" and a stray s. */
const either = (list: string[]) => [...list].sort((a, b) => b.length - a.length).join('|')
const AMOUNT = new RegExp(
  `(\\d[\\d,]*(?:\\.\\d+)?)\\s*(${either(Object.keys(MULTIPLIERS))})?\\s?(?:tk|taka|bdt|${either(CURRENCY)})?(?![\\p{L}\\p{M}\\p{N}_])`, 'u')
const DATE_NUMBERS = [
  /\b\d{4}-\d{1,2}(-\d{1,2})?\b/g,
  /\b\d{1,2}\/\d{1,2}(\/\d{2,4})?\b/g,
  new RegExp(`\\b\\d{1,2}(st|nd|rd|th)?\\s+(${MONTH_RE})\\b`, 'g'),
  new RegExp(`\\b(${MONTH_RE})\\s+\\d{1,2}(st|nd|rd|th)?\\b`, 'g'),
  /\b\d+ (days?|months?) ago\b/g,
]

/** The first amount in the text: "1,200", "1200tk", "৳ 350.50", "1.5k", "2 lakh", "৩৫০ টাকা". */
export function amount(text: string): number | null {
  // Skip numbers that are clearly dates: 2026-12-05, 5/12, "5 dec", "dec 5".
  const p = DATE_NUMBERS.reduce((s, re) => s.replace(re, ' '), fold(text).replace(/[৳$]/g, ' '))
  const m = AMOUNT.exec(p)
  if (!m) return null
  const v = Number(plainNumber(m[1])) * (MULTIPLIERS[m[2]] ?? 1)
  return Number.isFinite(v) && v > 0 ? v : null
}

// ---------------------------------------------------------------- the sentence → a draft

const QUESTION_START = /^(how|what|what's|whats|when|which|who|whom|why|where|did|do|does|is|are|was|were|can|could|should|show|list|compare|tell|give|find|am|have|has)\b/

/** Words that describe the entry but aren't its title. */
const NOT_TITLE = new Set([
  'spent', 'spend', 'paid', 'pay', 'bought', 'buy', 'for', 'on', 'with', 'via', 'by', 'using', 'from', 'to', 'at', 'in',
  'tk', 'taka', 'টাকা', 'bdt', 'usd', 'dollar', 'dollars', 'rs', 'inr', 'add', 'added', 'log', 'record', 'an', 'a', 'the', 'my',
  'i', 'of', 'and', 'expense', 'income', 'got', 'received', 'receive', 'earned', 'today', 'yesterday', 'tonight',
  'this', 'morning', 'evening', 'last', 'ago', 'day', 'days', 'before', 'cash', 'card', 'bank', 'transfer',
  'bkash', 'nagad', 'rocket', 'upay', 'k', 'lakh', 'lac', 'thousand', 'please', 'just', 'around', 'about',
  ...DAYS, 'mon', 'tue', 'tues', 'wed', 'thu', 'thur', 'thurs', 'fri', 'sat', 'sun',
  ...MONTHS.keys(),
])
const LOCAL_FILLER = new Set(foldAll([
  ...quickWords.filler, ...quickWords.today, ...quickWords.yesterday, ...quickWords.dayBeforeYesterday,
  ...quickWords.thousand, ...quickWords.lakh, ...quickWords.currency,
]))

/** True for "how much did I spend…", "show my budget", "who owes me?". */
export function looksLikeQuestion(text: string): boolean {
  const p = normalize(text)
  return /[?؟]$/.test(p) || p.startsWith('¿') || QUESTION_START.test(p) || says(p, QUESTION)
}

/** A draft from the text, or null when it doesn't look like an entry (no amount, or a question). */
export function parseEntry(text: string, book: Book, myUid: string | null, today: string): DraftEntry | null {
  if (looksLikeQuestion(text)) return null
  const value = amount(text)
  if (value === null) return null
  const type: TxType = looksLikeIncome(text) ? 'income' : 'expense'
  const cat = category(book, text, type) ?? (type === 'income' ? INCOME_CATEGORIES[INCOME_CATEGORIES.length - 1] : OTHER)
  const day = date(text, today)
  return {
    type,
    amount: value,
    title: entryTitle(text, book) || categoryName(cat),
    categoryId: cat.id,
    paymentMethod: paymentMethod(text) ?? PAYMENT_METHODS[0],
    date: day && day <= today ? day : today,
    paidBy: book.splitMode ? payer(text, book, myUid) : null,
  }
}

/** "Rahim paid 900 for dinner" or "dinner 900 paid by Rahim" in a split book. */
function payer(text: string, book: Book, myUid: string | null): string | null {
  const p = normalize(text)
  const by = /paid by ([\p{L}\p{M}]+)/u.exec(p)
  const first = /^([\p{L}\p{M}]+) (paid|spent|bought)\b/u.exec(p)
  return person(book, by?.[1], myUid) ?? person(book, first?.[1], myUid)
}

/** What's left once the amount, date, payment and filler words are taken out. */
function entryTitle(text: string, book: Book): string {
  const names = new Set(people(book).flatMap((x) => words(x.name)))
  const kept = words(text).filter((w) => !NOT_TITLE.has(w) && !LOCAL_FILLER.has(fold(w)) && !names.has(w) && !/\p{Nd}/u.test(w) && w.length > 1)
  const s = kept.slice(0, 5).join(' ')
  return s.charAt(0).toUpperCase() + s.slice(1)
}
