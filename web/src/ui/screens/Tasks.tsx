import { ArrowLeft, CalendarDays, Clock, Plus, Search, SlidersHorizontal, X } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { addDays, fullLabel, todayIso } from '../../core/dates'
import { memberName, type Book } from '../../core/models'
import {
  DEFAULT_FILTER, DUE_FILTERS, MAX_TASK_MINUTES, SECTION_LABEL, STATUS_FILTERS, TASK_PRIORITIES, TASK_STATUSES, UNASSIGNED,
  activeCount, applyFilter, canDeleteTask, canSetTaskStatus, canWriteTasks, counts, dueLabel, filterDueLabel,
  formatMinutes, grouped, isDone, isOverdue, localFirstDay, minutesFrom, totalMinutes,
  type DueFilter, type TaskFilter, type TaskPriority, type TaskStatus, type WorkTask,
} from '../../core/tasks'
import { useApp, useBook } from '../../state/app'
import { Avatar, Confirm, Empty, Loading, Sheet } from '../components/ui'
import { NotesEditor, NotesView } from '../components/NotesEditor'
import { plainNotes } from '../../core/notes'
import { asciiDigits, localDigits, t, tn } from '../../core/i18n'

/** firestore.rules allows 2,000 characters of notes, formatting included. */
const NOTES_MAX = 2000

const assigneeLabel = (b: Book, a: string, me: string | null) =>
  a === UNASSIGNED ? t('Unassigned') : a === me ? t('Assigned to me') : t('Assigned to {0}', memberName(b, a).split(' ')[0])

export default function Tasks() {
  const { tasks, uid, setTaskStatus } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const [filter, setFilter] = useState<TaskFilter>(DEFAULT_FILTER)
  const [showFilters, setShowFilters] = useState(false)
  const [editing, setEditing] = useState<WorkTask | 'new' | null>(null)

  if (tasks === null) return <Loading label={t('Loading tasks…')} />

  const today = todayIso()
  const firstDay = localFirstDay()
  const names = (id: string | null) => (id ? memberName(b, id) : '')
  const shown = applyFilter(tasks, filter, today, firstDay, names)
  const c = counts(tasks, today, firstDay)
  const canWrite = canWriteTasks(b, uid)
  const active = activeCount(filter)
  const logged = totalMinutes(shown)
  const set = (p: Partial<TaskFilter>) => setFilter((f) => ({ ...f, ...p }))
  const isOn = (status: TaskFilter['status'], due: DueFilter) => filter.status === status && filter.due === due

  return (
    <div className="page narrow">
      <header className="topbar">
        <button className="icon-btn" onClick={() => nav(-1)} aria-label={t('Back')}><ArrowLeft size={22} /></button>
        <h1>{t('Tasks')}</h1>
        {canWrite && <button className="btn sm" onClick={() => setEditing('new')}><Plus size={16} />{t('New task')}</button>}
      </header>

      <div className="stat-row">
        <Stat label={t('Open')} value={c.open} tone="primary" on={isOn('open', 'any')} onClick={() => set({ status: 'open', due: 'any', from: null, to: null })} />
        <Stat label={t('Due today')} value={c.dueToday} tone="warn" on={isOn('open', 'today')} onClick={() => set({ status: 'open', due: 'today', from: null, to: null })} />
        <Stat label={t('Overdue')} value={c.overdue} tone="expense" on={filter.due === 'overdue'} onClick={() => set({ status: 'open', due: 'overdue', from: null, to: null })} />
        <Stat label={t('Done this week')} value={c.doneThisWeek} tone="income" on={isOn('done', 'any')} onClick={() => set({ status: 'done', due: 'any', from: null, to: null })} />
      </div>

      <div className="hstack">
        <div className="grow" style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
          <Search size={18} style={{ position: 'absolute', insetInlineStart: 14 }} className="muted" />
          <input className="input" style={{ paddingInlineStart: 42 }} value={filter.query} onChange={(e) => set({ query: e.target.value })}
            placeholder={t('Search tasks, notes, people…')} aria-label={t('Search tasks')} />
        </div>
        <button className={`filter-btn${active ? ' on' : ''}`} onClick={() => setShowFilters(true)}
          aria-label={active ? t('Filters, {0} on', active) : t('Filters')} aria-haspopup="dialog">
          <SlidersHorizontal size={20} />
          {active > 0 && <span className="count" aria-hidden>{localDigits(active)}</span>}
        </button>
      </div>

      {active > 0 && (
        <div className="chips">
          {filter.status !== 'open' && <ActiveChip label={t(STATUS_FILTERS.find((s) => s.key === filter.status)!.label)} onRemove={() => set({ status: 'open' })} />}
          {filter.due !== 'any' && <ActiveChip label={filterDueLabel(filter)} onRemove={() => set({ due: 'any', from: null, to: null })} />}
          {filter.assignee !== null && <ActiveChip label={assigneeLabel(b, filter.assignee, uid)} onRemove={() => set({ assignee: null })} />}
          <button className="btn text sm" onClick={() => setFilter({ ...DEFAULT_FILTER, query: filter.query })}>{t('Clear all')}</button>
        </div>
      )}

      {shown.length === 0 ? (
        <div className="card">
          {tasks.length === 0
            ? <Empty emoji="✅" title={t('No tasks yet')} text={t("Keep track of things to do for {0}: who's doing what and by when. Everyone in the book sees the same list.", b.name)}>
                {canWrite && <button className="btn" onClick={() => setEditing('new')}>{t('Add a task')}</button>}
              </Empty>
            : <Empty emoji="🔍" title={t('Nothing here')} text={active === 0 && !filter.query.trim() ? t('All done. Nice work!') : t('No tasks match these filters.')} />}
        </div>
      ) : (
        <>
          {logged > 0 && <span className="hint" style={{ margin: '0 4px' }}>{tn('{0} task', '{0} tasks', shown.length)} · {t('{0} logged', formatMinutes(logged))}</span>}
          {grouped(shown, today, firstDay).map(([s, list]) => (
            <section key={s} className="stack" style={{ gap: 6 }}>
              <h2 className={`task-head${s === 'overdue' ? ' late' : ''}`}>{t(SECTION_LABEL[s])} <span>{localDigits(list.length)}</span></h2>
              <div className="card tight">
                {list.map((t) => (
                  <TaskRow key={t.id} t={t} b={b} today={today} canToggle={canSetTaskStatus(b, uid, t)}
                    onToggle={() => setTaskStatus(t, isDone(t) ? 'todo' : 'done')} onOpen={() => setEditing(t)} />
                ))}
              </div>
            </section>
          ))}
        </>
      )}

      {showFilters && <FilterSheet b={b} me={uid} current={filter} countFor={(f) => applyFilter(tasks, f, today, firstDay, names).length}
        onApply={setFilter} onClose={() => setShowFilters(false)} />}
      {editing && <TaskEditor initial={editing === 'new' ? null : editing}
        defaultDue={filter.due === 'today' ? today : filter.due === 'tomorrow' ? addDays(today, 1) : filter.due === 'range' ? filter.from : null}
        onClose={() => setEditing(null)} />}
    </div>
  )
}

function Stat({ label, value, tone, on, onClick }: { label: string; value: number; tone: string; on: boolean; onClick: () => void }) {
  return (
    <button className={`stat ${tone}${on ? ' on' : ''}`} onClick={onClick} aria-pressed={on}>
      <b>{localDigits(value)}</b><span>{label}</span>
    </button>
  )
}

function ActiveChip({ label, onRemove }: { label: string; onRemove: () => void }) {
  return <button className="chip on removable" onClick={onRemove} aria-label={t('Remove filter: {0}', label)}>{label}<X size={14} /></button>
}

function TaskRow({ t: task, b, today, canToggle, onToggle, onOpen }: {
  t: WorkTask; b: Book; today: string; canToggle: boolean; onToggle: () => void; onOpen: () => void
}) {
  const late = isOverdue(task, today)
  return (
    <div className={`row static task-row${isDone(task) ? ' done' : ''}`}>
      <input type="checkbox" className="check" checked={isDone(task)} disabled={!canToggle} onChange={onToggle}
        aria-label={isDone(task) ? t('Reopen {0}', task.title) : t('Mark {0} done', task.title)} />
      <button className="grow task-open" onClick={onOpen}>
        <span className="title" style={{ display: 'block' }}>{task.title}</span>
        <span className="meta">
          <span className={`prio ${task.priority}`}><i />{t(TASK_PRIORITIES.find((p) => p.key === task.priority)!.label)}</span>
          {task.dueDate && <span className={late ? 'expense-text' : ''} style={late ? { fontWeight: 700 } : undefined}>{dueLabel(task.dueDate, today, isDone(task))}</span>}
          {task.minutesSpent && <span aria-label={t('Time spent {0}', formatMinutes(task.minutesSpent))}><Clock size={12} />{formatMinutes(task.minutesSpent)}</span>}
          {task.status === 'doing' && <span className="badge doing">{t('In progress')}</span>}
        </span>
        {task.notes && <span className="sub" style={{ display: 'block' }}>{plainNotes(task.notes)}</span>}
      </button>
      {task.assignee && <span title={t('Assigned to {0}', memberName(b, task.assignee))}><Avatar small name={memberName(b, task.assignee)} id={task.assignee} photo={b.members[task.assignee]?.photoUrl} /></span>}
    </div>
  )
}

/** Changes stay in the sheet until "Show N tasks", which shows how many the choice leaves. */
function FilterSheet({ b, me, current, countFor, onApply, onClose }: {
  b: Book; me: string | null; current: TaskFilter; countFor: (f: TaskFilter) => number
  onApply: (f: TaskFilter) => void; onClose: () => void
}) {
  const [draft, setDraft] = useState(current)
  const set = (p: Partial<TaskFilter>) => setDraft((f) => ({ ...f, ...p }))
  const n = countFor(draft)
  const others = b.memberIds.filter((id) => id !== me)

  return (
    <Sheet title={t('Filter tasks')} onClose={onClose}>
      <div className="field"><span>{t('Status')}</span>
        <div className="chips">{STATUS_FILTERS.map((s) =>
          <button key={s.key} type="button" className={`chip${draft.status === s.key ? ' on' : ''}`} aria-pressed={draft.status === s.key} onClick={() => set({ status: s.key })}>{t(s.label)}</button>)}
        </div>
      </div>
      <div className="field"><span>{t('Due date')}</span>
        <div className="chips">{DUE_FILTERS.filter((d) => d.key !== 'range').map((d) =>
          <button key={d.key} type="button" className={`chip${draft.due === d.key ? ' on' : ''}`} aria-pressed={draft.due === d.key}
            onClick={() => set({ due: d.key, from: null, to: null })}>{t(d.label)}</button>)}
          <button type="button" className={`chip${draft.due === 'range' ? ' on' : ''}`} aria-pressed={draft.due === 'range'}
            onClick={() => set({ due: 'range', from: draft.from ?? todayIso(), to: draft.to ?? addDays(todayIso(), 6) })}>
            <CalendarDays size={14} />{t('Pick dates…')}
          </button>
        </div>
        {draft.due === 'range' && (
          <div className="hstack" style={{ gap: 10, marginTop: 6 }}>
            <label className="field grow"><span>{t('From')}</span>
              <input className="input" type="date" value={draft.from ?? ''} max={draft.to ?? undefined}
                onChange={(e) => set({ from: e.target.value || null })} /></label>
            <label className="field grow"><span>{t('To')}</span>
              <input className="input" type="date" value={draft.to ?? ''} min={draft.from ?? undefined}
                onChange={(e) => set({ to: e.target.value || null })} /></label>
          </div>
        )}
      </div>
      {b.memberIds.length > 1 && (
        <div className="field"><span>{t('Assigned to')}</span>
          <div className="chips">
            {([[null, t('Anyone')], ...(me ? [[me, t('Me')]] : []), ...others.map((id) => [id, memberName(b, id).split(' ')[0]]), [UNASSIGNED, t('Unassigned')]] as [string | null, string][]).map(([id, label]) =>
              <button key={id ?? 'any'} type="button" className={`chip${draft.assignee === id ? ' on' : ''}`} aria-pressed={draft.assignee === id}
                onClick={() => set({ assignee: id })}>{label}</button>)}
          </div>
        </div>
      )}
      <div className="sheet-actions">
        <button className="btn outline" onClick={() => setDraft({ ...DEFAULT_FILTER, query: draft.query })}>{t('Reset')}</button>
        <button className="btn grow" onClick={() => { onApply(draft); onClose() }}>{tn('Show {0} task', 'Show {0} tasks', n)}</button>
      </div>
    </Sheet>
  )
}

/** Adds a task (initial null) or edits one. People with a view-only role see it read-only. */
function TaskEditor({ initial, defaultDue, onClose }: { initial: WorkTask | null; defaultDue: string | null; onClose: () => void }) {
  const { saveTask, deleteTask, uid } = useApp()
  const b = useBook()
  const canEdit = canWriteTasks(b, uid)
  const today = todayIso()
  const [title, setTitle] = useState(initial?.title ?? '')
  const [notes, setNotes] = useState(initial?.notes ?? '')
  const [status, setStatus] = useState<TaskStatus>(initial?.status ?? 'todo')
  const [priority, setPriority] = useState<TaskPriority>(initial?.priority ?? 'medium')
  const [due, setDue] = useState<string | null>(initial ? initial.dueDate : defaultDue)
  const [assignee, setAssignee] = useState<string | null>(initial?.assignee ?? null)
  const m0 = initial?.minutesSpent ?? 0
  const [hours, setHours] = useState(m0 >= 60 ? String(Math.floor(m0 / 60)) : '')
  const [mins, setMins] = useState(m0 % 60 ? String(m0 % 60) : '')
  const [confirm, setConfirm] = useState(false)

  const spent = minutesFrom(hours, mins)
  const notesOk = notes.length <= NOTES_MAX
  // Blank or all zeros means "not tracked"; anything else must be a valid amount.
  const timeOk = spent !== null || (Number(hours || 0) === 0 && Number(mins || 0) === 0)
  const setSpent = (total: number) => {
    const t = Math.min(total, MAX_TASK_MINUTES)
    setHours(t >= 60 ? String(Math.floor(t / 60)) : '')
    setMins(t % 60 ? String(t % 60) : '')
  }
  const quick: [string | null, string][] = [[null, t('No date')], [today, t('Today')], [addDays(today, 1), t('Tomorrow')], [addDays(today, 7), t('In a week')]]
  const custom = due !== null && !quick.some(([d]) => d === due)

  const submit = () => {
    if (!title.trim() || !timeOk || !notesOk || !canEdit) return
    saveTask({
      id: initial?.id ?? '', title, notes, status, priority, dueDate: due, assignee, minutesSpent: spent,
      createdBy: initial?.createdBy ?? '', createdByName: initial?.createdByName ?? '',
      createdAtMillis: initial?.createdAtMillis ?? 0, completedAt: initial?.completedAt ?? null,
    })
    onClose()
  }

  return (
    <Sheet title={!initial ? t('New task') : canEdit ? t('Edit task') : t('Task')}
      subtitle={initial ? t('Added by {0}', initial.createdByName || memberName(b, initial.createdBy)) : undefined} onClose={onClose}>
      <form className="stack" style={{ gap: 14 }} onSubmit={(e) => { e.preventDefault(); submit() }}>
        <fieldset disabled={!canEdit} className="stack" style={{ gap: 14, border: 0, padding: 0, margin: 0 }}>
          <label className="field"><span>{t('What needs doing?')}</span>
            <input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required maxLength={200} /></label>
          <div className="field"><span>{t('Notes (optional)')}</span>
            {canEdit
              ? <NotesEditor value={notes} onChange={setNotes} maxLength={NOTES_MAX} label={t('Notes')} />
              : notes ? <NotesView md={notes} className="card flat" /> : <span className="hint">{t('No notes')}</span>}
            {notes.length > NOTES_MAX && <span className="error-text">{t('Notes are too long: {0} characters over. Formatting counts too.', notes.length - NOTES_MAX)}</span>}
          </div>

          <div className="field"><span>{t('Status')}</span>
            <div className="chips">{TASK_STATUSES.map((s) =>
              <button key={s.key} type="button" className={`chip${status === s.key ? ' on' : ''}`} aria-pressed={status === s.key} onClick={() => setStatus(s.key)}>{t(s.label)}</button>)}
            </div>
          </div>
          <div className="field"><span>{t('Priority')}</span>
            <div className="chips">{TASK_PRIORITIES.map((p) =>
              <button key={p.key} type="button" className={`chip${priority === p.key ? ' on' : ''}`} aria-pressed={priority === p.key} onClick={() => setPriority(p.key)}>
                <span className={`prio ${p.key}`}><i /></span>{t(p.label)}
              </button>)}
            </div>
          </div>
          <div className="field"><span>{t('Due')}</span>
            <div className="chips">
              {quick.map(([d, l]) => <button key={l} type="button" className={`chip${due === d ? ' on' : ''}`} aria-pressed={due === d} onClick={() => setDue(d)}>{l}</button>)}
              <label className={`chip${custom ? ' on' : ''}`} style={{ position: 'relative' }}>
                <CalendarDays size={14} />{custom ? fullLabel(due!) : t('Pick a date')}
                <input type="date" aria-label={t('Pick a due date')} value={due ?? ''} onChange={(e) => setDue(e.target.value || null)}
                  style={{ position: 'absolute', inset: 0, opacity: 0, cursor: 'pointer' }} />
              </label>
            </div>
          </div>

          <div className="field"><span>{t('Time spent (optional)')}</span>
            <div className="hstack" style={{ gap: 10 }}>
              <label className="unit-input grow">
                <input className="input" inputMode="numeric" placeholder="0" aria-label={t('Hours spent')} aria-invalid={!timeOk}
                  value={hours} onChange={(e) => setHours(asciiDigits(e.target.value).replace(/\D/g, '').slice(0, 4))} />
                <span aria-hidden>{t('hours')}</span></label>
              <label className="unit-input grow">
                <input className="input" inputMode="numeric" placeholder="0" aria-label={t('Minutes spent')} aria-invalid={!timeOk}
                  value={mins} onChange={(e) => setMins(asciiDigits(e.target.value).replace(/\D/g, '').slice(0, 4))} />
                <span aria-hidden>{t('min')}</span></label>
            </div>
            {canEdit && (
              <div className="chips" style={{ marginTop: 4 }}>
                {([[15, `+${formatMinutes(15)}`], [30, `+${formatMinutes(30)}`], [60, `+${formatMinutes(60)}`]] as [number, string][]).map(([add, l]) =>
                  <button key={l} type="button" className="chip" onClick={() => setSpent((spent ?? 0) + add)}>{l}</button>)}
                {(hours || mins) && <button type="button" className="chip" onClick={() => { setHours(''); setMins('') }}>{t('Clear')}</button>}
              </div>
            )}
            {!timeOk && <span className="error-text">{t('Up to {0} hours', MAX_TASK_MINUTES / 60)}</span>}
          </div>

          {(b.memberIds.length > 1 || assignee) && (
            <div className="field"><span>{t('Assigned to')}</span>
              <div className="chips">
                <button type="button" className={`chip${assignee === null ? ' on' : ''}`} aria-pressed={assignee === null} onClick={() => setAssignee(null)}>{t('Nobody')}</button>
                {b.memberIds.map((id) => (
                  <button key={id} type="button" className={`chip${assignee === id ? ' on' : ''}`} aria-pressed={assignee === id} onClick={() => setAssignee(id)}>
                    <Avatar small name={memberName(b, id)} id={id} photo={b.members[id]?.photoUrl} />{id === uid ? t('Me') : memberName(b, id)}
                  </button>
                ))}
              </div>
            </div>
          )}
        </fieldset>

        {canEdit && <button className="btn block" type="submit" disabled={!title.trim() || !timeOk || !notesOk}>{initial ? t('Save') : t('Add task')}</button>}
        {initial && canDeleteTask(b, uid, initial) && <button type="button" className="btn danger text" onClick={() => setConfirm(true)}>{t('Delete')}</button>}
      </form>
      {confirm && initial && <Confirm title={t('Delete task?')} text={t('It will be removed for everyone in {0}. You can undo right after.', b.name)}
        confirm={t('Delete')} danger onConfirm={() => { deleteTask(initial); onClose() }} onClose={() => setConfirm(false)} />}
    </Sheet>
  )
}
