// Mirrors app/.../data/Categories.kt. Colors are stored as ARGB numbers (0xFFRRGGBB) like Android.


import { t } from './i18n'

export interface Category {
  id: string
  name: string
  icon: string
  color: number
  forIncome: boolean
  custom: boolean
}

const cat = (id: string, name: string, icon: string, color: number, forIncome = false): Category =>
  ({ id, name, icon, color, forIncome, custom: false })

export const OTHER = cat('other', 'Other', 'more', 0xff78909c)

export const EXPENSE_CATEGORIES: Category[] = [
  cat('food', 'Food & Dining', 'restaurant', 0xffff7043),
  cat('groceries', 'Groceries', 'cart', 0xff66bb6a),
  cat('transport', 'Transport', 'car', 0xff42a5f5),
  cat('bills', 'Bills & Utilities', 'bolt', 0xffffca28),
  cat('rent', 'Rent & Home', 'home', 0xff8d6e63),
  cat('shopping', 'Shopping', 'bag', 0xffec407a),
  cat('health', 'Health', 'health', 0xffef5350),
  cat('education', 'Education', 'school', 0xff5c6bc0),
  cat('entertainment', 'Entertainment', 'movie', 0xffab47bc),
  cat('travel', 'Travel', 'flight', 0xff26c6da),
  cat('kids', 'Kids & Family', 'child', 0xffffa726),
  cat('gifts', 'Gifts & Charity', 'gift', 0xffd4e157),
  cat('personal', 'Personal Care', 'spa', 0xfff48fb1),
  OTHER,
]

export const INCOME_CATEGORIES: Category[] = [
  cat('salary', 'Salary', 'work', 0xff43a047, true),
  cat('business', 'Business', 'store', 0xff00897b, true),
  cat('investment', 'Investment', 'trending', 0xff1e88e5, true),
  cat('gift_in', 'Gift received', 'gift', 0xff7cb342, true),
  cat('other_income', 'Other income', 'savings', 0xff26a69a, true),
]

export const DEFAULT_CATEGORIES = [...EXPENSE_CATEGORIES, ...INCOME_CATEGORIES]

export const PICKABLE_ICONS = [
  'label', 'restaurant', 'cart', 'car', 'bolt', 'home', 'bag', 'health', 'school',
  'movie', 'flight', 'child', 'gift', 'spa', 'work', 'store', 'trending', 'savings',
  'pets', 'fitness', 'phone', 'coffee', 'build', 'more',
]

export const PICKABLE_COLORS = [
  0xffef5350, 0xffec407a, 0xffab47bc, 0xff7e57c2, 0xff5c6bc0, 0xff42a5f5,
  0xff26c6da, 0xff26a69a, 0xff66bb6a, 0xffd4e157, 0xffffca28, 0xffffa726,
  0xffff7043, 0xff8d6e63, 0xff78909c,
]

/** The name to show: built-in categories are translated, a custom one keeps the name it was given. */
export const categoryName = (c: Category) => (c.custom ? c.name : t(c.name))

/** 0xFFRRGGBB -> "#rrggbb" */
export const cssColor = (argb: number) => '#' + (argb % 0x1000000).toString(16).padStart(6, '0')

export const categoryToMap = (c: Category) =>
  ({ id: c.id, name: c.name, icon: c.icon, color: c.color, forIncome: c.forIncome })

export function parseCategory(raw: unknown): Category | null {
  if (!raw || typeof raw !== 'object') return null
  const m = raw as Record<string, unknown>
  if (typeof m.id !== 'string') return null
  return {
    id: m.id,
    name: typeof m.name === 'string' ? m.name : 'Custom',
    icon: typeof m.icon === 'string' ? m.icon : 'label',
    color: typeof m.color === 'number' ? m.color : 0xff607d8b,
    forIncome: m.forIncome === true,
    custom: true,
  }
}
