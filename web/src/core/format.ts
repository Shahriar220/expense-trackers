import { category, memberName, type Book, type Transaction } from './models'
import { asciiDigits, localDigits, locale, ltr } from './i18n'

export interface CurrencyOption { code: string; symbol: string; name: string }

export const CURRENCIES: CurrencyOption[] = [
  { code: 'BDT', symbol: '৳', name: 'Bangladeshi Taka' },
  { code: 'USD', symbol: '$', name: 'US Dollar' },
  { code: 'EUR', symbol: '€', name: 'Euro' },
  { code: 'GBP', symbol: '£', name: 'British Pound' },
  { code: 'INR', symbol: '₹', name: 'Indian Rupee' },
  { code: 'PKR', symbol: 'Rs', name: 'Pakistani Rupee' },
  { code: 'AED', symbol: 'AED', name: 'UAE Dirham' },
  { code: 'SAR', symbol: 'SAR', name: 'Saudi Riyal' },
  { code: 'MYR', symbol: 'RM', name: 'Malaysian Ringgit' },
  { code: 'SGD', symbol: 'S$', name: 'Singapore Dollar' },
  { code: 'CAD', symbol: 'C$', name: 'Canadian Dollar' },
  { code: 'AUD', symbol: 'A$', name: 'Australian Dollar' },
  { code: 'JPY', symbol: '¥', name: 'Japanese Yen' },
  { code: 'CNY', symbol: 'CN¥', name: 'Chinese Yuan' },
]

export const currencySymbol = (code: string) => CURRENCIES.find((c) => c.code === code)?.symbol ?? code

const numberFormats = new Map<string, Intl.NumberFormat>()
function numberFormat() {
  const l = locale()
  let f = numberFormats.get(l)
  if (!f) numberFormats.set(l, f = new Intl.NumberFormat(l, { minimumFractionDigits: 0, maximumFractionDigits: 2 }))
  return f
}

const money = (amount: number, currency: string) =>
  `${amount < 0 ? '-' : ''}${currencySymbol(currency)}${numberFormat().format(Math.abs(amount))}`

export const formatMoney = (amount: number, currency: string) => ltr(money(amount, currency))

/** An amount with its own sign in front, "+৳500", kept together in right-to-left text. */
export const signed = (sign: string, amount: number, currency: string) => ltr(sign + money(amount, currency))

/** 12500 -> 12.5K, for chart axes. */
export function formatCompact(amount: number): string {
  const a = Math.abs(amount)
  const s = a >= 1_000_000 ? `${(amount / 1_000_000).toFixed(1)}M` : a >= 1000 ? `${(amount / 1000).toFixed(1)}K` : amount.toFixed(0)
  return localDigits(s.replace('.0', ''))
}

/**
 * Digits of any script as 0-9, without thousands separators. A comma before the last one or two digits
 * is a decimal comma, "12,50", as Spanish speakers write it: thousands always come in threes.
 */
export const plainNumber = (text: string) =>
  asciiDigits(text).replace(/(^|[^\d.,])(\d+),(\d{1,2})(?![\d.,])/g, '$1$2.$3').replaceAll(',', '')

/** What an amount box keeps of the typed text. */
export const amountInput = (text: string) => asciiDigits(text).replace(/[^0-9.,]/g, '')

export function parseAmount(text: string): number | null {
  const v = Number(plainNumber(text).trim())
  return text.trim() !== '' && Number.isFinite(v) && v > 0 && v < 1e12 ? v : null
}

const esc = (s: string) => (/[",\n]/.test(s) ? `"${s.replaceAll('"', '""')}"` : s)

/** Same columns as the Android export. */
export function toCsv(book: Book, txs: Transaction[]): string {
  const rows = [...txs].sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : 0)).map((t) =>
    [t.date, t.type, t.title, category(book, t.categoryId).name, String(t.amount), book.currency, t.paymentMethod,
      memberName(book, t.paidBy), t.createdByName, t.note].map(esc).join(','))
  return ['Date,Type,Title,Category,Amount,Currency,Payment method,Paid by,Added by,Note', ...rows].join('\n') + '\n'
}

export function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  return ((parts[0]?.[0] ?? '?') + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase()
}

/** "120+35×2" -> 190. Same rules as the Android amount field: + - × ÷, no brackets, result > 0. */
export function evaluate(raw: string): number | null {
  const s = plainNumber(raw.replaceAll('×', '*').replaceAll('÷', '/')).replace(/\s+/g, '')
  if (!s) return null
  const tokens = s.match(/\d+(\.\d+)?|\.\d+|[+\-*/]/g) ?? []
  if (tokens.join('') !== s) return null
  const stack: (number | string)[] = []
  for (let i = 0; i < tokens.length; i++) {
    const t = tokens[i]
    if ((t === '*' || t === '/') && stack.length && i + 1 < tokens.length) {
      const left = stack.pop()
      const right = Number(tokens[++i])
      if (typeof left !== 'number' || Number.isNaN(right)) return null
      stack.push(t === '*' ? left * right : left / right)
    } else stack.push(/^[+\-*/]$/.test(t) ? t : Number(t))
  }
  let result = stack[0]
  if (typeof result !== 'number') return null
  for (let j = 1; j + 1 < stack.length; j += 2) {
    const op = stack[j], v = stack[j + 1]
    if (typeof v !== 'number') return null
    result = op === '+' ? result + v : result - v
  }
  return Number.isFinite(result) && result > 0 ? result : null
}
