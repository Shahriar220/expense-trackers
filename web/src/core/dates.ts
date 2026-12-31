// Dates are local calendar days as "YYYY-MM-DD"; months as "YYYY-MM". Firestore stores a
// Timestamp at local midnight, the same as the Android app.
import { locale, t } from './i18n'


const pad = (n: number) => String(n).padStart(2, '0')

export const isoOf = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
export const todayIso = () => isoOf(new Date())

export function dateOf(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(y, m - 1, d)
}

export const monthOf = (iso: string) => iso.slice(0, 7)
export const currentMonth = () => monthOf(todayIso())

export function addMonths(month: string, n: number): string {
  const [y, m] = month.split('-').map(Number)
  const d = new Date(y, m - 1 + n, 1)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}`
}

export const firstDay = (month: string) => `${month}-01`

export function daysInMonth(month: string): number {
  const [y, m] = month.split('-').map(Number)
  return new Date(y, m, 0).getDate()
}

export const dayOfMonth = (iso: string) => Number(iso.slice(8, 10))

export function addDays(iso: string, n: number): string {
  const d = dateOf(iso)
  d.setDate(d.getDate() + n)
  return isoOf(d)
}

/** Adds months keeping the day where possible (Jan 31 + 1 month = Feb 28), like java.time. */
export function addMonthsToDate(iso: string, n: number): string {
  const [y, m, day] = iso.split('-').map(Number)
  const target = new Date(y, m - 1 + n, 1)
  const last = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  target.setDate(Math.min(day, last))
  return isoOf(target)
}

export function monthLabel(month: string): string {
  return dateOf(firstDay(month)).toLocaleDateString(locale(), { month: 'long', year: 'numeric' })
}

export function shortMonthLabel(month: string): string {
  return dateOf(firstDay(month)).toLocaleDateString(locale(), { month: 'short' })
}

export function fullLabel(iso: string): string {
  return dateOf(iso).toLocaleDateString(locale(), { day: 'numeric', month: 'short', year: 'numeric' })
}

export function friendlyLabel(iso: string): string {
  const days = Math.round((dateOf(todayIso()).getTime() - dateOf(iso).getTime()) / 86_400_000)
  if (days === 0) return t('Today')
  if (days === 1) return t('Yesterday')
  return dateOf(iso).toLocaleDateString(locale(), { weekday: 'short', day: 'numeric', month: 'short' })
}
