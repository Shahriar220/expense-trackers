// Screen text in the chosen language. The English text is the key, and /i18n/<language>.json holds the
// translations, shared with the Android app (util/I18n.kt). Text without a translation stays in English.

export type Lang = 'en' | 'bn' | 'ar' | 'hi' | 'ur' | 'es'
export type Catalogue = Record<string, string | Record<string, string>>

/** `locale` formats numbers and dates, `speech` is for voice input. Names are in their own language. */
export const LANGUAGES: { code: Lang; name: string; locale: string; speech: string; rtl?: boolean }[] = [
  { code: 'en', name: 'English', locale: 'en-GB', speech: 'en-US' },
  { code: 'bn', name: 'বাংলা', locale: 'bn-BD', speech: 'bn-BD' },
  { code: 'ar', name: 'العربية', locale: 'ar', speech: 'ar-SA', rtl: true },
  { code: 'hi', name: 'हिन्दी', locale: 'hi-IN', speech: 'hi-IN' },
  { code: 'ur', name: 'اردو', locale: 'ur-PK', speech: 'ur-PK', rtl: true },
  // Mexican number style: "1,250.50", which is also how amounts are typed in the app.
  { code: 'es', name: 'Español', locale: 'es-MX', speech: 'es-ES' },
]

const info = (code: Lang) => LANGUAGES.find((l) => l.code === code)!

let current: Lang = 'en'
let table: Catalogue = {}
const listeners = new Set<() => void>()

export function setLanguage(lang: Lang, catalogue: Catalogue) {
  current = lang
  table = catalogue
  listeners.forEach((l) => l())
}
export const onLanguageChange = (l: () => void) => { listeners.add(l); return () => { listeners.delete(l) } }
export const language = () => current
export const isRtl = () => info(current).rtl === true

/** The first language in `wanted` (like navigator.languages) the app has, or English. */
export const pickLanguage = (wanted: readonly string[]): Lang =>
  wanted.map((w) => w.toLowerCase().split('-')[0]).map((w) => LANGUAGES.find((l) => l.code === w)?.code).find(Boolean) ?? 'en'

/** The person's own regional variant when it's the same language (en-US, es-AR), or the usual one. */
const regional = (usual: string) => {
  const own = typeof navigator === 'undefined' ? '' : navigator.language ?? ''
  return own.toLowerCase().split('-')[0] === current ? own : usual
}
export const speechLocale = () => regional(info(current).speech)
/** Bangla has its own digits; every other language here is written with 0–9 in apps. */
export const locale = () => {
  if (current === 'en') return regional('en-GB')
  return `${info(current).locale}-u-nu-${current === 'bn' ? 'beng' : 'latn'}`
}

/** Runs `fn` with English text, for what the AI model reads. `fn` must not be async. */
export function inEnglish<T>(fn: () => T): T {
  const saved = [current, table] as const
  current = 'en'
  table = {}
  try { return fn() } finally { [current, table] = saved }
}

// ---------------------------------------------------------------- digits

/** The first digit of each script people may type or dictate: Arabic, Persian/Urdu, Hindi, Bangla. */
const ZEROS = [0x0660, 0x06f0, 0x0966, 0x09e6]

/** ৩৫০ → 350, ٣٥٠٫٥ → 350.5 */
export const asciiDigits = (s: string) =>
  s.replace(/[٠-٩۰-۹०-९০-৯]/g, (c) => {
    const code = c.charCodeAt(0)
    return String(code - ZEROS.find((z) => code >= z && code <= z + 9)!)
  }).replaceAll('٫', '.').replaceAll('٬', ',')

/** 350 → ৩৫০ when the app is in Bangla. */
export const localDigits = (s: string | number) =>
  current === 'bn' ? String(s).replace(/\d/g, (d) => String.fromCharCode(0x09e6 + Number(d))) : String(s)

// ---------------------------------------------------------------- text

/** Keeps left-to-right text such as "-৳1,200" or a name in one piece inside a right-to-left sentence. */
export const isolate = (s: string) => (s && isRtl() ? `\u2068${s}\u2069` : s)
/** Always left to right: amounts, so the minus sign and the currency stay where they belong. */
export const ltr = (s: string) => (s && isRtl() ? `\u2066${s}\u2069` : s)

type Arg = string | number | null | undefined
const show = (a: Arg) => (typeof a === 'number' ? localDigits(a) : isolate(a ?? ''))
const fill = (s: string, args: Arg[]) => s.replace(/\{(\d)\}/g, (_, i: string) => show(args[Number(i)]))

const template = (key: string) => { const v = table[key]; return typeof v === 'string' ? v : key }

/** The text for `key`, an English sentence with {0}, {1}… where the arguments go. */
export const t = (key: string, ...args: Arg[]) => fill(template(key), args)

/** `one` or `many` (the key) by count. {0} is the count; more arguments follow as {1}, {2}… */
export function tn(one: string, many: string, n: number, ...args: Arg[]): string {
  const v = table[many]
  const s = v && typeof v === 'object'
    ? v[new Intl.PluralRules(info(current).locale).select(n)] ?? v.other
    : v ?? (n === 1 ? one : many)
  return fill(s, [n, ...args])
}

/** The template split around its {0}, {1}…: strings and argument numbers in turn, for text with elements in it. */
export const parts = (key: string): (string | number)[] =>
  template(key).split(/\{(\d)\}/).map((p, i) => (i % 2 ? Number(p) : p))

/** Marks a text that is translated later, where it is shown. */
export const msg = (key: string) => key
