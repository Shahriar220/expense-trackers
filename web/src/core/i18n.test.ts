// Every text of both apps has a translation in every language, and entries work in each of them.
import { afterEach, describe, expect, it } from 'vitest'
import { DEFAULT_CATEGORIES } from './categories'
import { CURRENCIES, formatMoney, parseAmount } from './format'
import { asciiDigits, inEnglish, LANGUAGES, pickLanguage, setLanguage, t, tn, type Catalogue, type Lang } from './i18n'
import { FREQUENCIES, parseBook, PAYMENT_METHODS, SPLIT_TYPES } from './models'
import { parseEntry } from './quickEntry'
import { PERMISSION_LABEL, ROLES } from './roles'
import { DUE_FILTERS, SECTION_LABEL, STATUS_FILTERS, TASK_PRIORITIES, TASK_STATUSES } from './tasks'

const web = import.meta.glob<string>(['../**/*.{ts,tsx}', '!../**/*.test.ts'], { query: '?raw', import: 'default', eager: true })
const android = import.meta.glob<string>('../../../app/src/main/java/**/*.kt', { query: '?raw', import: 'default', eager: true })
const files = import.meta.glob<Catalogue>('../../../i18n/??.json', { import: 'default', eager: true })
const catalogue = (lang: Lang) => files[`../../../i18n/${lang}.json`]
const translated = LANGUAGES.map((l) => l.code).filter((l) => l !== 'en')

// ---- the texts in the code: t('…'), tr("…") and so on, and tn / trn with a count

const QUOTED = `("(?:[^"\\\\\\n]|\\\\.)*"|'(?:[^'\\\\\\n]|\\\\.)*')`
const unquote = (s: string) => s.slice(1, -1).replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_, c: string) =>
  c === 'n' ? '\n' : c.length === 5 ? String.fromCharCode(parseInt(c.slice(1), 16)) : c)
const texts = new Set<string>()
const counted = new Set<string>()
function scan(sources: Record<string, string>, one: string, plural: string) {
  let found = 0
  for (const code of Object.values(sources)) {
    for (const m of code.matchAll(new RegExp(`(?<![\\w.])(?:${one})\\(\\s*${QUOTED}`, 'g'))) { texts.add(unquote(m[1])); found++ }
    for (const m of code.matchAll(new RegExp(`(?<![\\w.])(?:${plural})\\(\\s*${QUOTED},\\s*${QUOTED}`, 'g'))) { counted.add(unquote(m[2])); found++ }
  }
  return found
}
const found = { web: scan(web, 't|rich|msg', 'tn'), android: scan(android, 'tr|richText|msg', 'trn') }
// Labels that are translated where they are shown.
for (const list of [FREQUENCIES, SPLIT_TYPES, TASK_STATUSES, TASK_PRIORITIES, STATUS_FILTERS, DUE_FILTERS]) list.forEach((x) => texts.add(x.label))
Object.values(ROLES).forEach((r) => { texts.add(r.label); texts.add(r.description) })
for (const s of [...Object.values(PERMISSION_LABEL), ...Object.values(SECTION_LABEL), ...PAYMENT_METHODS]) texts.add(s)
for (const x of [...DEFAULT_CATEGORIES, ...CURRENCIES]) texts.add(x.name)
for (const s of ['Ocean', 'Sunset', 'Lavender', 'Forest', 'Midnight']) texts.add(s)
counted.forEach((k) => texts.delete(k))
// Hisab's how-to answers are in English only, except the one its suggestion asks for.
const invite = 'Go to More → Share & members. Invite someone by email, or give them the 6-character invite code; they enter it with “Join with invite code”. Everyone in a book sees entries instantly.'
texts.add(invite)

const slots = (s: string) => [...new Set(s.match(/\{\d\}/g) ?? [])].sort().join()

describe.each(translated)('%s texts', (lang) => {
  const table = catalogue(lang)

  it('are all there, and none is left over', () => {
    expect(Math.min(found.web, found.android)).toBeGreaterThan(400)
    const keys = new Set(Object.keys(table))
    expect([...texts, ...counted].filter((k) => !keys.has(k)), 'missing').toEqual([])
    expect([...keys].filter((k) => !texts.has(k) && !counted.has(k)), 'no longer used').toEqual([])
  })

  it('keep the values of the English text', () => {
    expect([...texts].filter((k) => typeof table[k] !== 'string' || !table[k] || slots(k) !== slots(table[k])), 'texts').toEqual([])
    const forms = new Intl.PluralRules(lang).resolvedOptions().pluralCategories
    for (const k of counted) {
      const own = table[k] as Record<string, string>
      // Spanish has "many" for millions; it falls back to "other".
      expect(forms.filter((f) => !own[f] && !(lang === 'es' && f === 'many')), k).toEqual([])
      // "one" and "two" may be spelled out; the other values must stay.
      for (const [form, s] of Object.entries(own)) {
        const spelled = ['zero', 'one', 'two'].includes(form)
        expect(slots(spelled ? s.replaceAll('{0}', '') : s), `${k} (${form})`).toBe(slots(spelled ? k.replaceAll('{0}', '') : k))
      }
    }
  })
})

// ---- using them

const today = '2026-12-12'
const home = parseBook('home', { name: 'Home', currency: 'BDT', ownerId: 'a', memberIds: ['a'], members: { a: { name: 'Ahmed' } } })
const use = (lang: Lang) => setLanguage(lang, lang === 'en' ? {} : catalogue(lang))
const entry = (text: string) => parseEntry(text, home, 'a', today)

describe('languages', () => {
  afterEach(() => use('en'))

  it('follows the browser, or falls back to English', () => {
    expect(pickLanguage(['fr-FR', 'bn-BD', 'en'])).toBe('bn')
    expect(pickLanguage(['fr-FR'])).toBe('en')
  })

  it('fills in values, digits and plurals', () => {
    const tasks = (n: number) => tn('{0} task', '{0} tasks', n)
    expect([tasks(1), tasks(2)]).toEqual(['1 task', '2 tasks'])
    use('bn')
    expect(tasks(25)).toContain('২৫')
    expect(formatMoney(125000.5, 'BDT')).toBe('৳১,২৫,০০০.৫')
    expect(inEnglish(() => t('Save'))).toBe('Save')
    expect(t('A text nobody translated')).toBe('A text nobody translated')
    use('ar')
    expect(new Set([1, 2, 3, 11].map((n) => tasks(n).replace(/\d/g, ''))).size).toBe(4)
    expect(formatMoney(-1250.5, 'BDT')).toBe('\u2066-৳1,250.5\u2069')
  })

  it('reads amounts in every script', () => {
    expect(['৩৫০', '٣٥٠٫٥', '1,250', '12,50', '४५०', '۵۰۰'].map(parseAmount)).toEqual([350, 350.5, 1250, 12.5, 450, 500])
    expect(asciiDigits('١٬٢٥٠٫٥')).toBe('1,250.5')
  })

  it.each([
    ['দুপুরের খাবার ৩৫০ বিকাশ', 350, 'food', 'Mobile banking', today],
    ['গতকাল বাজারে ২ হাজার টাকা খরচ করেছি', 2000, 'groceries', 'Cash', '2026-12-11'],
    ['بقالة ٣٥٠ ريال أمس بالبطاقة', 350, 'groceries', 'Card', '2026-12-11'],
    ['दवाई ४५० रुपये कार्ड', 450, 'health', 'Card', today],
    ['کل پیٹرول ۵۰۰ روپے', 500, 'transport', 'Cash', '2026-12-11'],
    ['ayer cena 12,50 euros tarjeta', 12.5, 'food', 'Card', '2026-12-11'],
    ['alquiler 8 mil', 8000, 'rent', 'Cash', today],
    ['বেতন ৮৫০০০', 85000, 'salary', 'Cash', today],
  ])('understands “%s”', (text, amount, categoryId, paymentMethod, date) => {
    expect(entry(text)).toMatchObject({ amount, categoryId, paymentMethod, date })
  })

  it.each(translated)('understands its own example entry in %s', (lang) => {
    use(lang)
    const d = entry(t('lunch 350 bkash'))
    expect(d).toMatchObject({ amount: 350, categoryId: 'food' })
    expect(d!.paymentMethod).not.toBe('Cash')
    // The other examples on screen: what the microphone hint suggests, and the short one.
    const hint = t('Say: “lunch 350 taka yesterday”').match(/[“”«](.+)[“”»]/)![1]
    expect(entry(hint), hint).toMatchObject({ amount: 350, categoryId: 'food', date: '2026-12-11' })
  })

  it('takes a question for a question', () => {
    for (const lang of translated) { use(lang); expect(entry(t('How much did I spend this month?') + ' 500'), lang).toBeNull() }
  })
})
