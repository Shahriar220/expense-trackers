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
import { categoryName, type Category } from '../core/categories'
import { canDeleteTask, canSetTaskStatus, canWriteTasks, type TaskStatus, type WorkTask } from '../core/tasks'
import * as auth from '../data/auth'
import { fbAuth } from '../data/firebase'
import { showLocal } from '../data/push'
import * as repo from '../data/repo'
import { getSettings, markAlertOnce, updateSettings, useSettings } from './settings'
import { t, tn } from '../core/i18n'

const TREND_MONTHS = 6

const roleName = (b: Book, uid: string | undefined) => t(ROLES[bookAccess(b, uid).role].label)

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
  /** Whether this account's email address is confirmed; null while checking. */
  const [emailOk, setEmailOk] = useState<boolean | null>(null)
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
    setEmailOk(null)
    if (!user?.email) return
    let current = true
    auth.emailConfirmed(user).then((ok) => { if (current) setEmailOk(ok) })
    return () => { current = false }
  }, [user])

  useEffect(() => {
    if (!user?.email || !emailOk) return
    return repo.observeInvites(user.email, setInvites)
  }, [user, emailOk])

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
        send(t('Added recurring: {0}', posted.join(', ')))
        if (getSettings().notifyRecurring) showLocal(t('Recurring transactions added'), posted.join(', '), 'recurring')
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
    const first = fresh[0]
    if (!first) return
    const more = fresh.length > 1 ? ` ${t('(+{0} more)', fresh.length - 1)}` : ''
    const text = `${t('{0} added {1} · {2}', first.createdByName, txLabel(b, first), formatMoney(first.amount, b.currency))}${more}`
    send(text)
    if (getSettings().notifyNew) showLocal(`${b.emoji} ${b.name}`, text, first.id)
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
      const title = level === 100 ? t('Over budget: {0}', label) : t('{0} is at {1}%', label, Math.floor(ratio * 100))
      const body = `${b.emoji} ` + t('{0}: spent {1} of {2} this month.', b.name, formatMoney(spent, b.currency), formatMoney(budget, b.currency))
      send(title)
      showLocal(title, body, `budget-${b.id}-${key}`)
    }
    const overall = budgetStatus(b, txs)
    if (overall.budget > 0) alert('all', t('Monthly budget'), overall.ratio, overall.spent, overall.budget)
    categoryBudgetStatus(b, txs).forEach(([c, s]) => alert(c.id, categoryName(c), s.ratio, s.spent, s.budget))
  }, [rangeTxs, latest, send])

  // ---- actions
  const actions = useMemo(() => {
    const cur = () => latest.current
    const run = (successMsg: string | null, fn: () => Promise<unknown>) => {
      fn().then(() => { if (successMsg) send(successMsg) }).catch((e: unknown) => {
        const code = (e as { code?: string }).code
        send(code === 'permission-denied'
          ? t("You don't have permission to do that in this book.")
          : e instanceof Error ? e.message : t('Something went wrong'))
      })
    }
    const allowed = (p: Permission, what: string) => {
      const { book: b, user: u } = cur()
      if (b && can(b, u?.uid, p)) return true
      send(t("Your role ({0}) can't {1}. Ask an admin.", roleName(b!, u?.uid), what))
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
        if (b.id !== bookId) { send(t('The book changed while you were editing. Nothing was saved.')); return false }
        const ok = existing
          ? canEdit(b, u.uid, existing) && (canAdd(b, u.uid, input.type) || existing.type === input.type)
          : canAdd(b, u.uid, input.type)
        if (!ok) {
          send(existing ? t("Your role ({0}) can't change this. Ask an admin.", roleName(b, u.uid)) : t("Your role ({0}) can't add this. Ask an admin.", roleName(b, u.uid)))
          return false
        }
        repo.saveTx(b.id, {
          ...input, title: input.title.trim(), note: input.note.trim(),
          id: existing?.id ?? '', createdBy: existing?.createdBy ?? u.uid,
          createdByName: existing?.createdByName ?? repo.displayName(u),
          createdAtMillis: existing?.createdAtMillis ?? Date.now(), recurringId: existing?.recurringId ?? null,
        }, u.uid)
        if (!existing && monthOf(input.date) !== m) setMonth(monthOf(input.date))
        send(existing ? t('Updated') : b.memberIds.length > 1 ? tn('Saved · shared with {0} other member', 'Saved · shared with {0} other members', b.memberIds.length - 1) : t('Saved'))
        return true
      },

      deleteTransaction(tx: Transaction) {
        const { book: b, user: u } = cur()
        if (!b) return
        if (!canDelete(b, u?.uid, tx)) {
          send(t("Your role ({0}) can't delete this. Ask an admin.", roleName(b, u?.uid)))
          return
        }
        repo.deleteTx(b.id, tx.id)
        send(t('Deleted “{0}”', txLabel(b, tx)), t('Undo'), () => repo.restoreTx(b.id, tx))
      },

      recordSettlement(from: string, to: string, amount: number, method: string, note = '') {
        const { book: b, user: u } = cur()
        if (!b || !u || from === to || amount <= 0 || !allowed('addExpense', t('record payments'))) return
        const title = `${memberName(b, from)} paid ${memberName(b, to)}` // stored; every app shows its own wording
        const id = repo.saveTx(b.id, {
          id: '', type: 'settlement', amount, title, categoryId: 'other', note: note.trim(), paymentMethod: method,
          date: todayIso(), paidBy: from, createdBy: u.uid, createdByName: repo.displayName(u),
          createdAtMillis: Date.now(), recurringId: null, splitType: 'exact', splits: { [to]: amount },
        }, u.uid)
        send(t('Recorded: {0} paid {1} {2}', memberName(b, from), memberName(b, to), formatMoney(amount, b.currency)), t('Undo'), () => repo.deleteTx(b.id, id))
      },

      addGuest(name: string) {
        if (!allowed('manageBook', t('add people'))) return
        run(t('{0} added', name), withBook((b) =>
          repo.updateBook(b.id, { [`guests.${GUEST_PREFIX}${crypto.randomUUID().slice(0, 8)}`]: name.trim() })))
      },

      removeGuest(id: string) {
        if (!allowed('manageBook', t('remove people'))) return
        run(null, withBook(async (b) => {
          const used = (await repo.getAll(b.id)).some((t) => t.paidBy === id || id in t.splits)
          if (used) { send(t('{0} is part of some expenses. Remove them from those first.', memberName(b, id))); return }
          const { deleteField } = await import('firebase/firestore')
          await repo.updateBook(b.id, { [`guests.${id}`]: deleteField() })
          send(t('{0} removed', memberName(b, id)))
        }))
      },

      async exportCsv(allTime: boolean) {
        const { book: b, monthTxs: mt, month: m } = cur()
        if (!b) return
        const list = allTime ? await repo.getAll(b.id) : mt
        if (!list.length) { send(t('Nothing to export')); return }
        const blob = new Blob([toCsv(b, list)], { type: 'text/csv;charset=utf-8' })
        const a = document.createElement('a')
        a.href = URL.createObjectURL(blob)
        a.download = `${b.name}_${allTime ? 'all' : m}.csv`.replace(/[^A-Za-z0-9_.-]/g, '_')
        a.click()
        URL.revokeObjectURL(a.href)
        send(tn('Exported {0} transaction', 'Exported {0} transactions', list.length))
      },

      // ---- books & sharing
      createBook(name: string, emoji: string, currency: string, splitMode: boolean, invites: [string, Access][] = []) {
        run(invites.length ? tn('Book created · {0} invite sent', 'Book created · {0} invites sent', invites.length) : t('Book created'), async () => {
          const u = cur().user
          if (!u) return
          const id = await repo.createBook(u, name, emoji, currency, splitMode)
          for (const [email, access] of invites) await repo.inviteEmail(id, email, access)
          updateSettings({ currentBookId: id })
        })
      },

      updateBook(fields: Record<string, unknown>, msg: string | null = t('Saved')) {
        if (!allowed('manageBook', t('change book settings'))) return
        run(msg, withBook((b) => repo.updateBook(b.id, fields)))
      },

      joinWithCode(code: string, onDone?: () => void) {
        run(null, async () => {
          const u = cur().user
          if (!u) return
          const id = await repo.joinWithCode(u, code)
          updateSettings({ currentBookId: id })
          send(t('Joined! You now share this book.'))
          onDone?.()
        })
      },

      acceptInvite(b: Book) {
        run(t('Joined {0}', b.name), async () => {
          const u = cur().user
          if (!u) return
          await repo.acceptInvite(u, b)
          updateSettings({ currentBookId: b.id })
        })
      },

      declineInvite(b: Book) {
        run(t('Invite declined'), async () => { const u = cur().user; if (u) await repo.declineInvite(u, b.id) })
      },

      inviteEmail(email: string, access: Access) {
        if (!allowed('manageMembers', t('invite people'))) return
        run(t('Invited {0} as {1}', email, t(ROLES[access.role].label)), withBook((b) => repo.inviteEmail(b.id, email, access)))
      },
      setInviteAccess(email: string, access: Access) {
        if (!allowed('manageMembers', t('change roles'))) return
        run(t('{0} will join as {1}', email, t(ROLES[access.role].label)), withBook((b) => repo.setInviteAccess(b.id, email, access)))
      },
      setCodeAccess(access: Access) {
        if (!allowed('manageMembers', t('change roles'))) return
        run(t('People joining with the code become {0}', t(ROLES[access.role].label)), withBook((b) => repo.setCodeAccess(b, access)))
      },
      setMemberAccess(memberUid: string, access: Access) {
        if (!allowed('manageMembers', t('change roles'))) return
        run(null, withBook(async (b) => {
          if (memberUid === b.ownerId) { send(t('The owner always has full access.')); return }
          await repo.setMemberAccess(b.id, memberUid, access)
          send(t('{0} is now {1}', memberName(b, memberUid), t(ROLES[access.role].label)))
        }))
      },
      cancelInvite(email: string) {
        if (!allowed('manageMembers', t('cancel invites'))) return
        run(null, withBook((b) => repo.cancelInvite(b.id, email)))
      },
      regenerateCode() {
        if (!allowed('manageMembers', t('change the invite code'))) return
        run(t('New invite code created'), withBook((b) => repo.regenerateCode(b)))
      },
      removeMember(memberUid: string) {
        if (!allowed('manageMembers', t('remove members'))) return
        run(t('Member removed'), withBook((b) => repo.removeMember(b.id, memberUid)))
      },
      leaveBook() {
        run(t('You left the book'), withBook(async (b, u) => {
          await repo.removeMember(b.id, u.uid)
          updateSettings({ currentBookId: null })
        }))
      },
      deleteBook() {
        run(t('Book deleted'), withBook(async (b) => {
          await repo.deleteBook(b)
          updateSettings({ currentBookId: null })
        }))
      },

      // ---- budgets & categories
      setMonthlyBudget(amount: number) {
        if (!allowed('manageBook', t('change budgets'))) return
        run(t('Budget updated'), withBook((b) => repo.updateBook(b.id, { monthlyBudget: amount })))
      },
      setCategoryBudget(categoryId: string, amount: number | null) {
        if (!allowed('manageBook', t('change budgets'))) return
        run(null, withBook((b) => repo.setCategoryBudget(b.id, categoryId, amount)))
      },
      saveCustomCategory(c: Category) {
        if (!allowed('manageBook', t('change categories'))) return
        run(t('Category saved'), withBook((b) => repo.saveCustomCategories(b.id, [...b.customCategories.filter((x) => x.id !== c.id), c])))
      },
      deleteCustomCategory(c: Category) {
        if (!allowed('manageBook', t('change categories'))) return
        run(t('Category deleted'), withBook((b) => repo.saveCustomCategories(b.id, b.customCategories.filter((x) => x.id !== c.id))))
      },

      // ---- recurring
      saveRule(r: RecurringRule) {
        if (!allowed('manageBook', t('set up recurring transactions'))) return
        run(t('Recurring transaction saved'), withBook(async (b, u) => {
          await repo.saveRule(b.id, { ...r, createdBy: r.createdBy || u.uid })
          const posted = await repo.processDueRules(b.id, u.uid, repo.displayName(u))
          if (posted.length) send(t('Added due: {0}', posted.join(', ')))
        }))
      },
      deleteRule(r: RecurringRule) {
        if (!allowed('manageBook', t('change recurring transactions'))) return
        run(t('Recurring transaction removed'), withBook((b) => repo.deleteRule(b.id, r.id)))
      },

      // ---- tasks
      saveTask(task: WorkTask) {
        const { book: b, user: u, tasks: list } = cur()
        if (!b || !u) return
        if (!canWriteTasks(b, u.uid)) { send(t("Your role ({0}) can't change tasks. Ask an admin.", roleName(b, u.uid))); return }
        const existing = list?.find((x) => x.id === task.id && task.id !== '')
        // Keep completedAt in step with the status, whichever way it changed.
        const completedAt = task.status !== 'done' ? null : existing?.status === 'done' ? existing.completedAt ?? todayIso() : todayIso()
        repo.saveTask(b.id, {
          ...task, title: task.title.trim(), notes: task.notes.trim(), completedAt,
          createdBy: existing?.createdBy ?? u.uid, createdByName: existing?.createdByName ?? repo.displayName(u),
          createdAtMillis: existing?.createdAtMillis ?? Date.now(),
        }, u.uid)
        send(existing ? t('Task updated') : t('Task added'))
      },
      /** Ticks a task off, reopens it or moves it to "in progress". */
      setTaskStatus(task: WorkTask, status: TaskStatus) {
        const { book: b, user: u } = cur()
        if (!b || !u) return
        if (!canSetTaskStatus(b, u.uid, task)) { send(t("Your role ({0}) can't change this task. Ask an admin.", roleName(b, u.uid))); return }
        if (task.status === status) return
        repo.setTaskStatus(b.id, task.id, status, status === 'done' ? todayIso() : null, u.uid)
        if (status === 'done') send(t('Done: {0}', task.title), t('Undo'), () => repo.setTaskStatus(b.id, task.id, task.status, task.completedAt, u.uid))
      },
      deleteTask(task: WorkTask) {
        const { book: b, user: u } = cur()
        if (!b) return
        if (!canDeleteTask(b, u?.uid, task)) { send(t("Your role ({0}) can't delete this task. Ask an admin.", roleName(b, u?.uid))); return }
        repo.deleteTask(b.id, task.id)
        send(t('Deleted “{0}”', task.title), t('Undo'), () => repo.restoreTask(b.id, task))
      },

      // ---- account
      sendConfirmation() {
        run(null, async () => {
          const u = cur().user
          if (!u) return
          await auth.sendConfirmation(u)
          send(t('Email sent to {0}. Open the link in it, then come back here.', u.email ?? ''))
        })
      },
      checkConfirmation() {
        run(null, async () => {
          const u = cur().user
          if (!u) return
          const ok = await auth.emailConfirmed(u)
          setEmailOk(ok)
          send(ok ? t('Email confirmed') : t('Not confirmed yet. Open the link in the email first.'))
        })
      },
      updateName(name: string) {
        run(t('Name updated'), async () => {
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
    user, uid, books, booksError, invites, emailOk, book, month, rangeTxs, monthTxs, allTxs, balances, rules, tasks,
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
