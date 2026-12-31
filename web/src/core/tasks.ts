// Mirrors app/.../data/Tasks.kt: the same task documents, filters, order and sections.
// Dates are local "YYYY-MM-DD" strings, so plain string comparison orders them.
import { addDays, isoOf, todayIso } from './dates'
import { can, canAddAnything, type Book } from './models'
import { plainNotes } from './notes'
import { locale, t, tn } from './i18n'

export type TaskStatus = 'todo' | 'doing' | 'done'
export type TaskPriority = 'low' | 'medium' | 'high'

export const TASK_STATUSES: { key: TaskStatus; label: string }[] = [
  { key: 'todo', label: 'To do' }, { key: 'doing', label: 'In progress' }, { key: 'done', label: 'Done' },
]
export const TASK_PRIORITIES: { key: TaskPriority; label: string }[] = [
  { key: 'low', label: 'Low' }, { key: 'medium', label: 'Medium' }, { key: 'high', label: 'High' },
]
const PRIORITY_RANK: Record<TaskPriority, number> = { low: 0, medium: 1, high: 2 }

export interface WorkTask {
  id: string
  title: string
  notes: string
  status: TaskStatus
  priority: TaskPriority
  dueDate: string | null
  /** A member's uid, or null when nobody has picked it up. */
  assignee: string | null
  createdBy: string
  createdByName: string
  createdAtMillis: number
  /** When it was ticked off; null while open. */
  completedAt: string | null
  /** Optional time spent so far, in minutes. null = not tracked. */
  minutesSpent: number | null
}

export const isDone = (t: WorkTask) => t.status === 'done'
export const isOverdue = (t: WorkTask, today: string) => !isDone(t) && t.dueDate !== null && t.dueDate < today

type TimestampLike = { toDate(): Date }
const isTs = (v: unknown): v is TimestampLike => !!v && typeof (v as TimestampLike).toDate === 'function'
const str = (v: unknown, d = '') => (typeof v === 'string' ? v : d)

export function parseTask(id: string, d: Record<string, unknown>): WorkTask {
  const status = TASK_STATUSES.some((s) => s.key === d.status) ? (d.status as TaskStatus) : 'todo'
  const priority = TASK_PRIORITIES.some((p) => p.key === d.priority) ? (d.priority as TaskPriority) : 'medium'
  const mins = typeof d.minutesSpent === 'number' && d.minutesSpent > 0 ? Math.round(d.minutesSpent) : null
  return {
    id,
    title: str(d.title),
    notes: str(d.notes),
    status,
    priority,
    dueDate: isTs(d.dueDate) ? isoOf(d.dueDate.toDate()) : null,
    assignee: typeof d.assignee === 'string' ? d.assignee : null,
    createdBy: str(d.createdBy),
    createdByName: str(d.createdByName),
    // Pending server timestamps read as null: treat brand-new local writes as "now".
    createdAtMillis: isTs(d.createdAt) ? d.createdAt.toDate().getTime() : Date.now(),
    completedAt: isTs(d.completedAt) ? isoOf(d.completedAt.toDate()) : null,
    minutesSpent: mins,
  }
}

// ---------------------------------------------------------------- Permissions (firestore.rules: match /tasks)

/** Everyone but view-only members can add tasks and edit any task. */
export const canWriteTasks = (b: Book, uid: string | null | undefined) => canAddAnything(b, uid) || can(b, uid, 'manageBook')

/** The assignee may always move their own task along, even with a view-only role. */
export const canSetTaskStatus = (b: Book, uid: string | null | undefined, t: WorkTask) =>
  canWriteTasks(b, uid) || (!!uid && t.assignee === uid)

/** Your own tasks, or anyone's with book management. */
export const canDeleteTask = (b: Book, uid: string | null | undefined, t: WorkTask) =>
  can(b, uid, 'manageBook') || (t.createdBy === uid && canWriteTasks(b, uid))

// ---------------------------------------------------------------- Filters

export type StatusFilter = 'open' | 'todo' | 'doing' | 'done' | 'all'
export const STATUS_FILTERS: { key: StatusFilter; label: string }[] = [
  { key: 'open', label: 'Open' }, { key: 'todo', label: 'To do' }, { key: 'doing', label: 'In progress' },
  { key: 'done', label: 'Done' }, { key: 'all', label: 'All' },
]
const statusMatches = (f: StatusFilter, s: TaskStatus) => (f === 'all' ? true : f === 'open' ? s !== 'done' : f === s)

/** Date filters, all on the due date. 'range' uses from/to, both included. */
export type DueFilter = 'any' | 'overdue' | 'today' | 'tomorrow' | 'thisWeek' | 'next7' | 'thisMonth' | 'noDate' | 'range'
export const DUE_FILTERS: { key: DueFilter; label: string }[] = [
  { key: 'any', label: 'Any date' }, { key: 'overdue', label: 'Overdue' }, { key: 'today', label: 'Today' },
  { key: 'tomorrow', label: 'Tomorrow' }, { key: 'thisWeek', label: 'This week' }, { key: 'next7', label: 'Next 7 days' },
  { key: 'thisMonth', label: 'This month' }, { key: 'noDate', label: 'No date' }, { key: 'range', label: 'Pick dates' },
]

/** Assignee filter value for tasks nobody has picked up. */
export const UNASSIGNED = '-'

export interface TaskFilter {
  status: StatusFilter
  due: DueFilter
  from: string | null
  to: string | null
  /** null = anyone, UNASSIGNED, or a uid. */
  assignee: string | null
  query: string
}
export const DEFAULT_FILTER: TaskFilter = { status: 'open', due: 'any', from: null, to: null, assignee: null, query: '' }

/** How many filters differ from the defaults; the search box isn't counted, it's always in view. */
export const activeCount = (f: TaskFilter) => [f.status !== 'open', f.due !== 'any', f.assignee !== null].filter(Boolean).length

/** First day of the week as 0 = Sunday … 6 = Saturday, from the browser's locale. */
export function localFirstDay(): number {
  try {
    const loc = new Intl.Locale(navigator.language) as Intl.Locale & { getWeekInfo?: () => { firstDay: number }; weekInfo?: { firstDay: number } }
    const first = loc.getWeekInfo?.().firstDay ?? loc.weekInfo?.firstDay
    if (first) return first % 7
  } catch { /* older browsers */ }
  return 1
}

/** First day of the week holding [today]. */
export function weekStart(today: string, firstDay: number): string {
  const [y, m, d] = today.split('-').map(Number)
  const dow = new Date(y, m - 1, d).getDay()
  return addDays(today, -((dow - firstDay + 7) % 7))
}

export function matchesDue(t: WorkTask, f: TaskFilter, today: string, firstDay: number): boolean {
  const d = t.dueDate
  switch (f.due) {
    case 'any': return true
    case 'noDate': return d === null
    case 'overdue': return isOverdue(t, today)
    case 'today': return d === today
    case 'tomorrow': return d === addDays(today, 1)
    case 'thisWeek': { if (!d) return false; const s = weekStart(today, firstDay); return d >= s && d < addDays(s, 7) }
    case 'next7': return d !== null && d >= today && d < addDays(today, 7)
    case 'thisMonth': return d !== null && d.slice(0, 7) === today.slice(0, 7)
    case 'range': return d !== null && (f.from === null || d >= f.from) && (f.to === null || d <= f.to)
  }
}

export function matches(t: WorkTask, f: TaskFilter, today: string, firstDay: number, names: (uid: string | null) => string = () => ''): boolean {
  if (!statusMatches(f.status, t.status)) return false
  if (!matchesDue(t, f, today, firstDay)) return false
  if (f.assignee === UNASSIGNED ? t.assignee !== null : f.assignee !== null && t.assignee !== f.assignee) return false
  const q = f.query.trim().toLowerCase()
  return !q || [t.title, plainNotes(t.notes), names(t.assignee)].some((x) => x.toLowerCase().includes(q))
}

const cmp = <T>(a: T, b: T) => (a < b ? -1 : a > b ? 1 : 0)
const MAX = '9999-12-31'
const MIN = '0000-01-01'

/**
 * Open work first: soonest due (overdue first), then higher priority, then oldest.
 * Done work after, most recently finished first.
 */
export function compareTasks(a: WorkTask, b: WorkTask): number {
  if (isDone(a) !== isDone(b)) return isDone(a) ? 1 : -1
  const byDate = isDone(a)
    ? cmp(b.completedAt ?? MIN, a.completedAt ?? MIN)
    : cmp(a.dueDate ?? MAX, b.dueDate ?? MAX)
  return byDate || PRIORITY_RANK[b.priority] - PRIORITY_RANK[a.priority] || a.createdAtMillis - b.createdAtMillis
}

export const applyFilter = (tasks: WorkTask[], f: TaskFilter, today: string, firstDay: number, names?: (uid: string | null) => string) =>
  tasks.filter((t) => matches(t, f, today, firstDay, names)).sort(compareTasks)

export type TaskSection = 'overdue' | 'today' | 'tomorrow' | 'thisWeek' | 'later' | 'noDate' | 'done'
export const SECTION_LABEL: Record<TaskSection, string> = {
  overdue: 'Overdue', today: 'Today', tomorrow: 'Tomorrow', thisWeek: 'Later this week', later: 'Later',
  noDate: 'No due date', done: 'Done',
}
const SECTION_ORDER: TaskSection[] = ['overdue', 'today', 'tomorrow', 'thisWeek', 'later', 'noDate', 'done']

export function section(t: WorkTask, today: string, firstDay: number): TaskSection {
  const d = t.dueDate
  if (isDone(t)) return 'done'
  if (d === null) return 'noDate'
  if (d < today) return 'overdue'
  if (d === today) return 'today'
  if (d === addDays(today, 1)) return 'tomorrow'
  if (d < addDays(weekStart(today, firstDay), 7)) return 'thisWeek'
  return 'later'
}

/** [tasks] already sorted, grouped in section order. */
export function grouped(tasks: WorkTask[], today: string, firstDay: number): [TaskSection, WorkTask[]][] {
  const map = new Map<TaskSection, WorkTask[]>()
  tasks.forEach((t) => { const s = section(t, today, firstDay); map.set(s, [...(map.get(s) ?? []), t]) })
  return SECTION_ORDER.filter((s) => map.has(s)).map((s) => [s, map.get(s)!])
}

export interface TaskCounts { open: number; dueToday: number; overdue: number; doneThisWeek: number }

export function counts(tasks: WorkTask[], today: string, firstDay: number): TaskCounts {
  const ws = weekStart(today, firstDay)
  return {
    open: tasks.filter((t) => !isDone(t)).length,
    dueToday: tasks.filter((t) => !isDone(t) && t.dueDate === today).length,
    overdue: tasks.filter((t) => isOverdue(t, today)).length,
    doneThisWeek: tasks.filter((t) => isDone(t) && t.completedAt !== null && t.completedAt >= ws).length,
  }
}

// ---------------------------------------------------------------- Time spent

/** Most time a task can log: 1,000 hours. Matches firestore.rules. */
export const MAX_TASK_MINUTES = 60_000

export const totalMinutes = (tasks: WorkTask[]) => tasks.reduce((a, t) => a + (t.minutesSpent ?? 0), 0)

/** 45 → "45m", 120 → "2h", 90 → "1h 30m". */
export function formatMinutes(minutes: number): string {
  const h = Math.floor(minutes / 60), m = minutes % 60
  return h === 0 ? t('{0}m', m) : m === 0 ? t('{0}h', h) : t('{0}h {1}m', h, m)
}

/** Hours and minutes typed in the editor → total minutes; null when blank, zero or invalid. */
export function minutesFrom(hours: string, minutes: string): number | null {
  const h = hours.trim() || '0', m = minutes.trim() || '0'
  if (!/^\d+$/.test(h) || !/^\d+$/.test(m)) return null
  const total = Number(h) * 60 + Number(m)
  return total >= 1 && total <= MAX_TASK_MINUTES ? total : null
}

// ---------------------------------------------------------------- Labels

const shortDate = (iso: string, withYear: boolean) => {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(y, m - 1, d).toLocaleDateString(locale(), { day: 'numeric', month: 'short', ...(withYear ? { year: 'numeric' } : {}) })
}

/** "Today", "Tomorrow", "Fri", "12 Dec", "3 days late"… */
export function dueLabel(d: string, today: string, done: boolean): string {
  const [y, m, day] = d.split('-').map(Number)
  const [ty, tm, td] = today.split('-').map(Number)
  const days = Math.round((new Date(y, m - 1, day).getTime() - new Date(ty, tm - 1, td).getTime()) / 86_400_000)
  if (days === 0) return t('Today')
  if (days === 1) return t('Tomorrow')
  if (days === -1) return done ? t('Yesterday') : t('Yesterday · late')
  if (days < 0 && !done) return tn('{0} day late', '{0} days late', -days)
  if (days >= 2 && days <= 6) return new Date(y, m - 1, day).toLocaleDateString(locale(), { weekday: 'short' })
  return shortDate(d, y !== ty)
}

export function rangeLabel(from: string | null, to: string | null): string {
  if (!from) return to ? t('Until {0}', shortDate(to, false)) : t('Pick dates')
  if (!to || to === from) return shortDate(from, false)
  return `${shortDate(from, false)} – ${shortDate(to, false)}`
}

export const filterDueLabel = (f: TaskFilter) =>
  f.due === 'range' ? rangeLabel(f.from, f.to) : t(DUE_FILTERS.find((d) => d.key === f.due)!.label)

export { todayIso }
