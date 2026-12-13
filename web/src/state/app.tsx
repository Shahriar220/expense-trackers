// App state and actions: the web twin of ui/MainViewModel.kt. Same permission checks, same
// messages, same Firestore writes.
import { onAuthStateChanged, type User } from 'firebase/auth'
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { balances as computeBalances, budgetStatus, categoryBudgetStatus, type PersonBalance } from '../core/analytics'
import { addMonths, currentMonth, monthOf, todayIso } from '../core/dates'
import { formatMoney, toCsv } from '../core/format'
import {
  GUEST_PREFIX, bookAccess, can, canAdd, canAddAnything, canDelete, canEdit, memberName, txLabel,
  type Book, type RecurringRule, type SplitType, type Transaction, type TxType,
} from '../core/models'
import { ROLES, type Access, type Permission } from '../core/roles'
import type { Category } from '../core/categories'
import { canDeleteTask, canSetTaskStatus, canWriteTasks, type TaskStatus, type WorkTask } from '../core/tasks'
import * as auth from '../data/auth'
import { fbAuth } from '../data/firebase'
import { showLocal } from '../data/push'
import * as repo from '../data/repo'
import { getSettings, markAlertOnce, updateSettings, useSettings } from './settings'

const TREND_MONTHS = 6

export interface Toast { id: number; text: string; actionLabel?: string; action?: () => void }

export interface TxInput {
  type: TxType; amount: number; title: string; categoryId: string; note: string; paymentMethod: string
  date: string; paidBy: string; splitType: SplitType; splits: Record<string, number>
}

function useLatest<T>(v: T) {
  const r = useRef(v)
  useEffect(() => { r.current = v })
  return r
}

function useAppState() {
  const settings = useSettings()
  const [user, setUser] = useState<User | null | undefined>(undefined)
  const [books, setBooks] = useState<Book[] | null>(null)
  const [booksError, setBooksError] = useState<string | null>(null)
  const [invites, setInvites] = useState<Book[]>([])
  const [month, setMonth] = useState(currentMonth())
  const [rangeTxs, setRangeTxs] = useState<Transaction[] | null>(null)
  const [allTxs, setAllTxs] = useState<Transaction[] | null>(null)
  const [rules, setRules] = useState<RecurringRule[]>([])
  /** The current book's tasks; null while loading. */
  const [tasks, setTasks] = useState<WorkTask[] | null>(null)
  const [toasts, setToasts] = useState<Toast[]>([])

  // ---- messages
  const toastId = useRef(0)
  const dismissToast = useCallback((id: number) => setToasts((t) => t.filter((x) => x.id !== id)), [])
  const send = useCallback((text: string, actionLabel?: string, action?: () => void) => {
    const id = ++toastId.current
    setToasts((t) => [...t.slice(-2), { id, text, actionLabel, action }])
    setTimeout(() => dismissToast(id), action ? 6000 : 3500)
  }, [dismissToast])

  // ---- auth & books
  useEffect(() => onAuthStateChanged(fbAuth(), (u) => {
    setUser(u)
    if (!u) { setBooks(null); setInvites([]) }
  }), [])

  useEffect(() => {
    if (!user) return
    setBooksError(null)
    return repo.observeMyBooks(user.uid, setBooks, (e) => setBooksError(e.message))
  }, [user])

  useEffect(() => {
    if (!user?.email) return
    return repo.observeInvites(user.email, setInvites)
  }, [user])

  // A notification link like /?book=ID opens that book.
  useEffect(() => {
    const id = new URLSearchParams(location.search).get('book')
    if (id) {
      updateSettings({ currentBookId: id })
      history.replaceState(null, '', location.pathname)
    }
  }, [])

  const book = useMemo(
    () => books?.find((b) => b.id === settings.currentBookId) ?? books?.[0] ?? null,
    [books, settings.currentBookId],
  )
  const bookId = book?.id
  const splitBookId = book?.splitMode ? book.id : undefined
  const uid = user?.uid ?? null

  // ---- transactions
  useEffect(() => {
    setRangeTxs(null)
    if (!bookId) return
    return repo.observeMonths(bookId, addMonths(month, -(TREND_MONTHS - 1)), month, setRangeTxs)
  }, [bookId, month])

  useEffect(() => {
    setAllTxs(null)
    if (!splitBookId) return
    return repo.observeAll(splitBookId, setAllTxs)
  }, [splitBookId])

  useEffect(() => {
    setRules([])
    if (!bookId) return
    return repo.observeRules(bookId, setRules)
  }, [bookId])

  useEffect(() => {
    setTasks(null)
    if (!bookId) return
    return repo.observeTasks(bookId, setTasks)
  }, [bookId])

  const monthTxs = useMemo(() => (rangeTxs ?? []).filter((t) => monthOf(t.date) === month), [rangeTxs, month])
  const balances: PersonBalance[] = useMemo(
    () => (book?.splitMode && allTxs ? computeBalances(book, allTxs) : []),
    [book, allTxs],
  )

  // ---- background work, like the view-model's init block
  const latest = useLatest({ user, book, books, rangeTxs, allTxs, month, monthTxs, tasks })

  // Post due recurring transactions when the book changes.
  useEffect(() => {
    const { user: u, book: b } = latest.current
    if (!bookId || !u || !b || !canAddAnything(b, u.uid)) return
    repo.processDueRules(bookId, u.uid, repo.displayName(u)).then((posted) => {
      if (posted.length) {
        send(`Added recurring: ${posted.join(', ')}`)
        if (getSettings().notifyRecurring) showLocal('Recurring transactions added', posted.join(', '), 'recurring')
      }
    }).catch(() => undefined) // offline, or the book isn't on the server yet: try next time
  }, [bookId, latest, send])

  // Heads-up when someone else adds something while the site is open.
  const sessionStart = useRef(Date.now())
  const announced = useRef(new Set<string>())
  useEffect(() => {
    const { user: u, book: b } = latest.current
    if (!rangeTxs || !u || !b) return
    const fresh = rangeTxs.filter((t) => t.createdBy !== u.uid && t.createdAtMillis > sessionStart.current && !announced.current.has(t.id))
    fresh.forEach((t) => announced.current.add(t.id))
    const t = fresh[0]
    if (!t) return
    const more = fresh.length > 1 ? ` (+${fresh.length - 1} more)` : ''
    const text = `${t.createdByName} added ${txLabel(b, t)} · ${formatMoney(t.amount, b.currency)}${more}`
    send(text)
    if (getSettings().notifyNew) showLocal(`${b.emoji} ${b.name}`, text, t.id)
  }, [rangeTxs, latest, send])

  // Budget alerts at 80% and 100%, once per month each.
  useEffect(() => {
    const { book: b } = latest.current
    if (!b || !rangeTxs || !getSettings().notifyBudget) return
    const now = currentMonth()
    const txs = rangeTxs.filter((t) => monthOf(t.date) === now)
    const alert = (key: string, label: string, ratio: number, spent: number, budget: number) => {
      const level = ratio >= 1 ? 100 : ratio >= 0.8 ? 80 : 0
      if (!level || !markAlertOnce(`${b.id}|${key}|${now}|${level}`)) return
      const title = level === 100 ? `Over budget: ${label}` : `${label} is at ${Math.floor(ratio * 100)}%`
      const body = `${b.emoji} ${b.name}: spent ${formatMoney(spent, b.currency)} of ${formatMoney(budget, b.currency)} this month.`
      send(title)
      showLocal(title, body, `budget-${b.id}-${key}`)
    }
    const overall = budgetStatus(b, txs)
    if (overall.budget > 0) alert('all', 'Monthly budget', overall.ratio, overall.spent, overall.budget)
    categoryBudgetStatus(b, txs).forEach(([c, s]) => alert(c.id, c.name, s.ratio, s.spent, s.budget))
  }, [rangeTxs, latest, send])

  // ---- actions
  const actions = useMemo(() => {
    const cur = () => latest.current
    const run = (successMsg: string | null, fn: () => Promise<unknown>) => {
      fn().then(() => { if (successMsg) send(successMsg) }).catch((e: unknown) => {
        const code = (e as { code?: string }).code
        send(code === 'permission-denied'
          ? "You don't have permission to do that in this book."
          : e instanceof Error ? e.message : 'Something went wrong')
      })
    }
    const allowed = (p: Permission, what: string) => {
      const { book: b, user: u } = cur()
      if (b && can(b, u?.uid, p)) return true
      send(`Your role (${ROLES[bookAccess(b!, u?.uid).role].label}) can't ${what}. Ask an admin.`)
      return false
    }
    const withBook = (fn: (b: Book, u: User) => Promise<unknown>) => () => {
      const { book: b, user: u } = cur()
      return b && u ? fn(b, u) : Promise.resolve()
    }

    return {
      setMonth,
      shiftMonth: (d: number) => setMonth((m) => addMonths(m, d)),
      selectBook: (id: string) => updateSettings({ currentBookId: id }),

      saveTransaction(bookId: string, existing: Transaction | null, input: TxInput): boolean {
        const { book: b, user: u, month: m } = cur()
        if (!b || !u) return false
        if (b.id !== bookId) { send('The book changed while you were editing. Nothing was saved.'); return false }
        const ok = existing
          ? canEdit(b, u.uid, existing) && (canAdd(b, u.uid, input.type) || existing.type === input.type)
          : canAdd(b, u.uid, input.type)
        if (!ok) {
          send(`Your role (${ROLES[bookAccess(b, u.uid).role].label}) can't ${existing ? 'change' : 'add'} this. Ask an admin.`)
          return false
        }
        repo.saveTx(b.id, {
          ...input, title: input.title.trim(), note: input.note.trim(),
          id: existing?.id ?? '', createdBy: existing?.createdBy ?? u.uid,
          createdByName: existing?.createdByName ?? repo.displayName(u),
          createdAtMillis: existing?.createdAtMillis ?? Date.now(), recurringId: existing?.recurringId ?? null,
        }, u.uid)
        if (!existing && monthOf(input.date) !== m) setMonth(monthOf(input.date))
        send(existing ? 'Updated' : b.memberIds.length > 1 ? `Saved · shared with ${b.memberIds.length - 1} other member(s)` : 'Saved')
        return true
      },

      deleteTransaction(tx: Transaction) {
        const { book: b, user: u } = cur()
        if (!b) return
        if (!canDelete(b, u?.uid, tx)) {
          send(`Your role (${ROLES[bookAccess(b, u?.uid).role].label}) can't delete this. Ask an admin.`)
          return
        }
        repo.deleteTx(b.id, tx.id)
        send(`Deleted “${txLabel(b, tx)}”`, 'Undo', () => repo.restoreTx(b.id, tx))
      },

      recordSettlement(from: string, to: string, amount: number, method: string, note = '') {
        const { book: b, user: u } = cur()
        if (!b || !u || from === to || amount <= 0 || !allowed('addExpense', 'record payments')) return
        const title = `${memberName(b, from)} paid ${memberName(b, to)}`
        const id = repo.saveTx(b.id, {
          id: '', type: 'settlement', amount, title, categoryId: 'other', note: note.trim(), paymentMethod: method,
          date: todayIso(), paidBy: from, createdBy: u.uid, createdByName: repo.displayName(u),
          createdAtMillis: Date.now(), recurringId: null, splitType: 'exact', splits: { [to]: amount },
        }, u.uid)
        send(`Recorded: ${title} ${formatMoney(amount, b.currency)}`, 'Undo', () => repo.deleteTx(b.id, id))
      },

      addGuest(name: string) {
        if (!allowed('manageBook', 'add people')) return
        run(`${name} added`, withBook((b) =>
          repo.updateBook(b.id, { [`guests.${GUEST_PREFIX}${crypto.randomUUID().slice(0, 8)}`]: name.trim() })))
      },

      removeGuest(id: string) {
        if (!allowed('manageBook', 'remove people')) return
        run(null, withBook(async (b) => {
          const used = (await repo.getAll(b.id)).some((t) => t.paidBy === id || id in t.splits)
          if (used) { send(`${memberName(b, id)} is part of some expenses. Remove them from those first.`); return }
          const { deleteField } = await import('firebase/firestore')
          await repo.updateBook(b.id, { [`guests.${id}`]: deleteField() })
          send(`${memberName(b, id)} removed`)
        }))
      },

      async exportCsv(allTime: boolean) {
        const { book: b, monthTxs: mt, month: m } = cur()
        if (!b) return
        const list = allTime ? await repo.getAll(b.id) : mt
        if (!list.length) { send('Nothing to export'); return }
        const blob = new Blob([toCsv(b, list)], { type: 'text/csv;charset=utf-8' })
        const a = document.createElement('a')
        a.href = URL.createObjectURL(blob)
        a.download = `${b.name}_${allTime ? 'all' : m}.csv`.replace(/[^A-Za-z0-9_.-]/g, '_')
        a.click()
        URL.revokeObjectURL(a.href)
        send(`Exported ${list.length} transaction(s)`)
      },

      // ---- books & sharing
      createBook(name: string, emoji: string, currency: string, splitMode: boolean, invites: [string, Access][] = []) {
        run(invites.length ? `Book created · ${invites.length} invite(s) sent` : 'Book created', async () => {
          const u = cur().user
          if (!u) return
          const id = await repo.createBook(u, name, emoji, currency, splitMode)
          for (const [email, access] of invites) await repo.inviteEmail(id, email, access)
          updateSettings({ currentBookId: id })
        })
      },

      updateBook(fields: Record<string, unknown>, msg: string | null = 'Saved') {
        if (!allowed('manageBook', 'change book settings')) return
        run(msg, withBook((b) => repo.updateBook(b.id, fields)))
      },

      joinWithCode(code: string, onDone?: () => void) {
        run(null, async () => {
          const u = cur().user
          if (!u) return
          const id = await repo.joinWithCode(u, code)
          updateSettings({ currentBookId: id })
          send('Joined! You now share this book.')
          onDone?.()
        })
      },

      acceptInvite(b: Book) {
        run(`Joined ${b.name}`, async () => {
          const u = cur().user
          if (!u) return
          await repo.acceptInvite(u, b)
          updateSettings({ currentBookId: b.id })
        })
      },

      declineInvite(b: Book) {
        run('Invite declined', async () => { const u = cur().user; if (u) await repo.declineInvite(u, b.id) })
      },

      inviteEmail(email: string, access: Access) {
        if (!allowed('manageMembers', 'invite people')) return
        run(`Invited ${email} as ${ROLES[access.role].label}`, withBook((b) => repo.inviteEmail(b.id, email, access)))
      },
      setInviteAccess(email: string, access: Access) {
        if (!allowed('manageMembers', 'change roles')) return
        run(`${email} will join as ${ROLES[access.role].label}`, withBook((b) => repo.setInviteAccess(b.id, email, access)))
      },
      setCodeAccess(access: Access) {
        if (!allowed('manageMembers', 'change roles')) return
        run(`People joining with the code become ${ROLES[access.role].label}`, withBook((b) => repo.setCodeAccess(b, access)))
      },
      setMemberAccess(memberUid: string, access: Access) {
        if (!allowed('manageMembers', 'change roles')) return
        run(null, withBook(async (b) => {
          if (memberUid === b.ownerId) { send('The owner always has full access.'); return }
          await repo.setMemberAccess(b.id, memberUid, access)
          send(`${memberName(b, memberUid)} is now ${ROLES[access.role].label}`)
        }))
      },
      cancelInvite(email: string) {
        if (!allowed('manageMembers', 'cancel invites')) return
        run(null, withBook((b) => repo.cancelInvite(b.id, email)))
      },
      regenerateCode() {
        if (!allowed('manageMembers', 'change the invite code')) return
        run('New invite code created', withBook((b) => repo.regenerateCode(b)))
      },
      removeMember(memberUid: string) {
        if (!allowed('manageMembers', 'remove members')) return
        run('Member removed', withBook((b) => repo.removeMember(b.id, memberUid)))
      },
      leaveBook() {
        run('You left the book', withBook(async (b, u) => {
          await repo.removeMember(b.id, u.uid)
          updateSettings({ currentBookId: null })
        }))
      },
      deleteBook() {
        run('Book deleted', withBook(async (b) => {
          await repo.deleteBook(b)
          updateSettings({ currentBookId: null })
        }))
      },

      // ---- budgets & categories
      setMonthlyBudget(amount: number) {
        if (!allowed('manageBook', 'change budgets')) return
        run('Budget updated', withBook((b) => repo.updateBook(b.id, { monthlyBudget: amount })))
      },
      setCategoryBudget(categoryId: string, amount: number | null) {
        if (!allowed('manageBook', 'change budgets')) return
        run(null, withBook((b) => repo.setCategoryBudget(b.id, categoryId, amount)))
      },
      saveCustomCategory(c: Category) {
        if (!allowed('manageBook', 'change categories')) return
        run('Category saved', withBook((b) => repo.saveCustomCategories(b.id, [...b.customCategories.filter((x) => x.id !== c.id), c])))
      },
      deleteCustomCategory(c: Category) {
        if (!allowed('manageBook', 'change categories')) return
        run('Category deleted', withBook((b) => repo.saveCustomCategories(b.id, b.customCategories.filter((x) => x.id !== c.id))))
      },

      // ---- recurring
      saveRule(r: RecurringRule) {
        if (!allowed('manageBook', 'set up recurring transactions')) return
        run('Recurring transaction saved', withBook(async (b, u) => {
          await repo.saveRule(b.id, { ...r, createdBy: r.createdBy || u.uid })
          const posted = await repo.processDueRules(b.id, u.uid, repo.displayName(u))
          if (posted.length) send(`Added due: ${posted.join(', ')}`)
        }))
      },
      deleteRule(r: RecurringRule) {
        if (!allowed('manageBook', 'change recurring transactions')) return
        run('Recurring transaction removed', withBook((b) => repo.deleteRule(b.id, r.id)))
      },

      // ---- tasks
      saveTask(t: WorkTask) {
        const { book: b, user: u, tasks: list } = cur()
        if (!b || !u) return
        if (!canWriteTasks(b, u.uid)) { send(`Your role (${ROLES[bookAccess(b, u.uid).role].label}) can't change tasks. Ask an admin.`); return }
        const existing = list?.find((x) => x.id === t.id && t.id !== '')
        // Keep completedAt in step with the status, whichever way it changed.
        const completedAt = t.status !== 'done' ? null : existing?.status === 'done' ? existing.completedAt ?? todayIso() : todayIso()
        repo.saveTask(b.id, {
          ...t, title: t.title.trim(), notes: t.notes.trim(), completedAt,
          createdBy: existing?.createdBy ?? u.uid, createdByName: existing?.createdByName ?? repo.displayName(u),
          createdAtMillis: existing?.createdAtMillis ?? Date.now(),
        }, u.uid)
        send(existing ? 'Task updated' : 'Task added')
      },
      /** Ticks a task off, reopens it or moves it to "in progress". */
      setTaskStatus(t: WorkTask, status: TaskStatus) {
        const { book: b, user: u } = cur()
        if (!b || !u) return
        if (!canSetTaskStatus(b, u.uid, t)) { send(`Your role (${ROLES[bookAccess(b, u.uid).role].label}) can't change this task. Ask an admin.`); return }
        if (t.status === status) return
        repo.setTaskStatus(b.id, t.id, status, status === 'done' ? todayIso() : null, u.uid)
        if (status === 'done') send(`Done: ${t.title}`, 'Undo', () => repo.setTaskStatus(b.id, t.id, t.status, t.completedAt, u.uid))
      },
      deleteTask(t: WorkTask) {
        const { book: b, user: u } = cur()
        if (!b) return
        if (!canDeleteTask(b, u?.uid, t)) { send(`Your role (${ROLES[bookAccess(b, u?.uid).role].label}) can't delete this task. Ask an admin.`); return }
        repo.deleteTask(b.id, t.id)
        send(`Deleted “${t.title}”`, 'Undo', () => repo.restoreTask(b.id, t))
      },

      // ---- account
      updateName(name: string) {
        run('Name updated', async () => {
          const u = cur().user
          if (!u) return
          await auth.updateDisplayName(name)
          await repo.renameEverywhere(u, name.trim(), (cur().books ?? []).map((b) => b.id))
        })
      },
      signOut() {
        run(null, async () => {
          await auth.signOut()
          updateSettings({ currentBookId: null })
        })
      },
    }
  }, [latest, send])

  return {
    user, uid, books, booksError, invites, book, month, rangeTxs, monthTxs, allTxs, balances, rules, tasks,
    toasts, send, dismissToast, ...actions,
  }
}

export type AppState = ReturnType<typeof useAppState>
const Ctx = createContext<AppState | null>(null)

export function AppProvider({ children }: { children: ReactNode }) {
  const state = useAppState()
  return <Ctx.Provider value={state}>{children}</Ctx.Provider>
}

export function useApp(): AppState {
  const v = useContext(Ctx)
  if (!v) throw new Error('useApp outside AppProvider')
  return v
}

/** The current book; only use under screens that render once a book exists. */
export function useBook(): Book {
  const b = useApp().book
  if (!b) throw new Error('No book selected')
  return b
}
