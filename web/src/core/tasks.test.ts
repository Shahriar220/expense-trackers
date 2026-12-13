// Same cases as the Android TasksTest.
import { describe, expect, it } from 'vitest'
import { parseBook } from './models'
import { accessOf } from './roles'
import {
  DEFAULT_FILTER, UNASSIGNED, applyFilter, canDeleteTask, canSetTaskStatus, canWriteTasks, compareTasks, counts,
  formatMinutes, grouped, minutesFrom, section, totalMinutes, weekStart,
  type TaskFilter, type TaskPriority, type TaskStatus, type WorkTask,
} from './tasks'

/** Wednesday 16 Dec 2026; Monday weeks start 14 Dec. JS days: 0 = Sunday, 1 = Monday, 6 = Saturday. */
const today = '2026-12-16'
const MON = 1, SAT = 6, SUN = 0

const t = (id: string, due: string | null, o: { status?: TaskStatus; priority?: TaskPriority; assignee?: string; created?: number; completed?: string; mins?: number } = {}): WorkTask => ({
  id, title: id, notes: '', status: o.status ?? 'todo', priority: o.priority ?? 'medium', dueDate: due,
  assignee: o.assignee ?? null, createdBy: '', createdByName: '', createdAtMillis: o.created ?? 0,
  completedAt: o.completed ?? null, minutesSpent: o.mins ?? null,
})

const tasks = [
  t('late', '2026-12-13'),
  t('lateDone', '2026-12-13', { status: 'done', completed: today }),
  t('today', today, { assignee: 'ana' }),
  t('tomorrow', '2026-12-17', { status: 'doing' }),
  t('sunday', '2026-12-20'),
  t('nextMon', '2026-12-21'),
  t('nextMonth', '2027-01-05'),
  t('undated', null, { assignee: 'bo' }),
]
const ids = (f: Partial<TaskFilter>, first = MON) => new Set(applyFilter(tasks, { ...DEFAULT_FILTER, ...f }, today, first).map((x) => x.id))
const set = (...x: string[]) => new Set(x)

describe('task filters', () => {
  it('open hides done, done shows only done', () => {
    expect(ids({}).has('lateDone')).toBe(false)
    expect(ids({ status: 'done' })).toEqual(set('lateDone'))
    expect(ids({ status: 'doing' })).toEqual(set('tomorrow'))
    expect(ids({ status: 'all' }).size).toBe(tasks.length)
  })
  it('overdue counts only open tasks before today', () => {
    expect(ids({ status: 'all', due: 'overdue' })).toEqual(set('late'))
  })
  it('today, tomorrow and no date', () => {
    expect(ids({ due: 'today' })).toEqual(set('today'))
    expect(ids({ due: 'tomorrow' })).toEqual(set('tomorrow'))
    expect(ids({ due: 'noDate' })).toEqual(set('undated'))
  })
  it('this week follows the first day of the week', () => {
    expect(weekStart(today, MON)).toBe('2026-12-14')
    expect(weekStart(today, SAT)).toBe('2026-12-12')
    expect(weekStart(today, SUN)).toBe('2026-12-13')
    expect(ids({ due: 'thisWeek' })).toEqual(set('today', 'tomorrow', 'sunday'))
    expect(ids({ due: 'thisWeek' }, SAT)).toEqual(set('late', 'today', 'tomorrow'))
    expect(ids({ due: 'thisWeek' }, SUN)).toEqual(set('late', 'today', 'tomorrow'))
  })
  it('next 7 days starts today and skips overdue', () => {
    expect(ids({ due: 'next7' })).toEqual(set('today', 'tomorrow', 'sunday', 'nextMon'))
  })
  it('this month is the calendar month, overdue included', () => {
    expect(ids({ due: 'thisMonth' })).toEqual(set('late', 'today', 'tomorrow', 'sunday', 'nextMon'))
  })
  it('date range includes both ends and allows open ends', () => {
    expect(ids({ due: 'range', from: '2026-12-17', to: '2026-12-21' })).toEqual(set('tomorrow', 'sunday', 'nextMon'))
    expect(ids({ due: 'range', from: '2026-12-21', to: null })).toEqual(set('nextMon', 'nextMonth'))
    expect(ids({ due: 'range', from: null, to: '2026-12-15' })).toEqual(set('late'))
  })
  it('assignee and search', () => {
    expect(ids({ assignee: 'ana' })).toEqual(set('today'))
    expect(ids({ assignee: UNASSIGNED })).toEqual(set('late', 'tomorrow', 'sunday', 'nextMon', 'nextMonth'))
    expect(ids({ query: 'SUN' })).toEqual(set('sunday'))
    const byName = applyFilter(tasks, { ...DEFAULT_FILTER, query: 'Bob' }, today, MON, (id) => (id === 'bo' ? 'Bob' : ''))
    expect(byName.map((x) => x.id)).toEqual(['undated'])
  })
  it('filters combine', () => {
    expect(ids({ due: 'today', assignee: UNASSIGNED })).toEqual(set())
    expect(ids({ status: 'done', due: 'thisMonth' })).toEqual(set('lateDone'))
  })
})

describe('task order and grouping', () => {
  it('puts soonest first, then priority, undated last, done at the end', () => {
    const list = [
      t('a', today, { priority: 'low', created: 1 }), t('b', today, { priority: 'high', created: 2 }), t('c', null),
      t('d', '2026-12-15'), t('e', null, { status: 'done', completed: '2026-12-14' }),
      t('f', null, { status: 'done', completed: today }), t('g', today, { priority: 'low', created: 0 }),
    ]
    expect(list.sort(compareTasks).map((x) => x.id)).toEqual(['d', 'b', 'g', 'a', 'c', 'f', 'e'])
  })
  it('sections', () => {
    const s = (d: string | null, status: TaskStatus = 'todo') => section(t('x', d, { status }), today, MON)
    expect([s('2026-12-15'), s(today), s('2026-12-17'), s('2026-12-20'), s('2026-12-21'), s(null), s('2026-12-15', 'done')])
      .toEqual(['overdue', 'today', 'tomorrow', 'thisWeek', 'later', 'noDate', 'done'])
    const groups = grouped(applyFilter(tasks, { ...DEFAULT_FILTER, status: 'all' }, today, MON), today, MON)
    expect(groups.map((g) => g[0])).toEqual(['overdue', 'today', 'tomorrow', 'thisWeek', 'later', 'noDate', 'done'])
  })
  it('counts', () => {
    expect(counts(tasks, today, MON)).toEqual({ open: 7, dueToday: 1, overdue: 1, doneThisWeek: 1 })
  })
})

describe('task time and permissions', () => {
  it('time spent formats, parses and adds up', () => {
    expect([formatMinutes(45), formatMinutes(120), formatMinutes(90)]).toEqual(['45m', '2h', '1h 30m'])
    expect(minutesFrom('1', '30')).toBe(90)
    expect(minutesFrom('', '150')).toBe(150)
    expect(minutesFrom(' 2 ', '')).toBe(120)
    expect(minutesFrom('', '')).toBeNull()
    expect(minutesFrom('0', '0')).toBeNull()
    expect(minutesFrom('1001', '0')).toBeNull()
    expect(minutesFrom('x', '5')).toBeNull()
    expect(totalMinutes([t('a', null, { mins: 30 }), t('b', null), t('c', null, { mins: 75 })])).toBe(105)
  })
  it('follow roles, and assignees may tick off their own task', () => {
    const b = {
      ...parseBook('b', { ownerId: 'owner', memberIds: ['owner', 'contrib', 'viewer'] }),
      roles: { contrib: accessOf('contributor'), viewer: accessOf('viewer') },
    }
    const byOwner = { ...t('1', null, { assignee: 'viewer' }), createdBy: 'owner' }
    const byContrib = { ...t('2', null), createdBy: 'contrib' }
    expect(canWriteTasks(b, 'contrib')).toBe(true)
    expect(canWriteTasks(b, 'viewer')).toBe(false)
    expect(canSetTaskStatus(b, 'viewer', byOwner)).toBe(true)
    expect(canSetTaskStatus(b, 'viewer', byContrib)).toBe(false)
    expect(canDeleteTask(b, 'contrib', byContrib)).toBe(true)
    expect(canDeleteTask(b, 'contrib', byOwner)).toBe(false)
    expect(canDeleteTask(b, 'owner', byContrib)).toBe(true)
    expect(canDeleteTask(b, 'viewer', byOwner)).toBe(false)
  })
})
