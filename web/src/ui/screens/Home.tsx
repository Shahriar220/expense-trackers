import { ArrowDownLeft, ArrowUpRight, ChevronDown, ListChecks, Scale, Sparkles, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { ASSISTANT_NAME } from '../../core/assistantBriefing'
import { budgetStatus, byCategory, dailyExpenses, summary } from '../../core/analytics'
import { categoryName } from '../../core/categories'
import { currentMonth, dayOfMonth, friendlyLabel, todayIso } from '../../core/dates'
import { formatMoney, signed } from '../../core/format'
import { canAddAnything, type Book, type Transaction } from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { counts as taskCounts, localFirstDay } from '../../core/tasks'
import { Avatar, CategoryIcon, Empty, MonthSwitcher, Progress, SectionTitle, TxRow } from '../components/ui'
import { BookEditor, BookSwitcher, InviteCard, JoinBookSheet } from '../sheets/BookSheets'
import { localDigits, t, tn } from '../../core/i18n'

export function Home() {
  const { monthTxs, rangeTxs, month, invites, acceptInvite, declineInvite, createBook, uid, balances } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const [sheet, setSheet] = useState<'switch' | 'create' | 'join' | null>(null)
  const s = summary(monthTxs)
  const budget = budgetStatus(b, monthTxs)
  const cats = byCategory(b, monthTxs).slice(0, 5)
  const loading = rangeTxs === null
  const me = balances.find((x) => x.id === uid)

  return (
    <div className="page">
      <header className="topbar wrap">
        <button className="book-btn" onClick={() => setSheet('switch')} aria-label={t('Book: {0}. Switch book', b.name)}>
          <span className="em">{b.emoji}</span><span>{b.name}</span><ChevronDown size={18} />
        </button>
        <div className="grow" />
        <button className="hstack" onClick={() => nav('/share')} style={{ background: 'none', border: 0, cursor: 'pointer', gap: 0 }} aria-label={t('Share and members')}>
          {b.memberIds.slice(0, 4).map((id, i) => (
            <span key={id} style={{ marginInlineStart: i ? -10 : 0, border: '2px solid var(--bg)', borderRadius: '50%' }}>
              <Avatar name={b.members[id]?.name ?? '?'} id={id} photo={b.members[id]?.photoUrl} small />
            </span>
          ))}
          <span className="icon-btn" style={{ marginInlineStart: 4 }}><UserPlus size={20} /></span>
        </button>
        <MonthSwitcher />
      </header>

      {invites.map((x) => <InviteCard key={x.id} b={x} onAccept={() => acceptInvite(x)} onDecline={() => declineInvite(x)} />)}

      <section className="hero" aria-label={t('This month')}>
        <div className="label">{t('Balance')}</div>
        <div className="big">{formatMoney(s.balance, b.currency)}</div>
        <div className="hero-row">
          <div className="hero-chip"><ArrowDownLeft size={20} /><div><small>{t('Income')}</small><b>{formatMoney(s.income, b.currency)}</b></div></div>
          <div className="hero-chip"><ArrowUpRight size={20} /><div><small>{t('Spent')}</small><b>{formatMoney(s.expense, b.currency)}</b></div></div>
        </div>
        {budget.budget > 0 && (
          <>
            <div className="bar"><i style={{ width: `${Math.min(100, budget.ratio * 100)}%` }} /></div>
            <div className="label" style={{ marginTop: 6 }}>
              {t('Budget {0}% used', Math.round(budget.ratio * 100))} · {budget.remaining >= 0 ? t('{0} left', formatMoney(budget.remaining, b.currency)) : t('{0} over', formatMoney(-budget.remaining, b.currency))}
            </div>
          </>
        )}
      </section>

      {b.splitMode && (
        <button className="card row" onClick={() => nav('/balances')} style={{ padding: 16 }}>
          <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><Scale size={20} /></span>
          <span className="grow">
            <span className="title" style={{ display: 'block' }}>{t('Balances')}</span>
            <span className="sub" style={{ display: 'block' }}>
              {!me || Math.abs(me.net) < 0.01 ? t("You're all settled up") : me.net > 0 ? t("You're owed {0}", formatMoney(me.net, b.currency)) : t('You owe {0}', formatMoney(-me.net, b.currency))}
            </span>
          </span>
          <span className={`amt ${me && me.net > 0 ? 'income' : me && me.net < 0 ? 'expense' : ''}`}>{me ? formatMoney(me.net, b.currency) : ''}</span>
        </button>
      )}

      <button className="card row" onClick={() => nav('/assistant')} style={{ padding: 16 }}>
        <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><Sparkles size={20} /></span>
        <span className="grow">
          <span className="title" style={{ display: 'block' }}>{t('Ask {0}', ASSISTANT_NAME)}</span>
          <span className="sub" style={{ display: 'block' }}>{t('Type “lunch 350 bkash”, or ask what you spent')}</span>
        </span>
      </button>

      <TasksCard />

      {b.memberIds.length === 1 && (
        <button className="card row" onClick={() => nav('/share')} style={{ padding: 16 }}>
          <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><UserPlus size={20} /></span>
          <span className="grow">
            <span className="title" style={{ display: 'block' }}>{t('Share this book')}</span>
            <span className="sub" style={{ display: 'block', whiteSpace: 'normal' }}>{t('Invite your spouse or family so you both see every expense live.')}</span>
          </span>
        </button>
      )}

      <div className="grid-2">
        <div className="stack">
          <SectionTitle>{t('Daily spending')}</SectionTitle>
          <div className="card"><DailyChart b={b} txs={monthTxs} month={month} /></div>
        </div>
        <div className="stack">
          <SectionTitle action={<button className="btn text" onClick={() => nav('/budgets')}>{t('Budgets')}</button>}>{t('Top categories')}</SectionTitle>
          <div className="card tight">
            {cats.length === 0 ? <p className="muted" style={{ padding: 14 }}>{t('No spending this month yet.')}</p> : cats.map((c) => {
              const limit = b.categoryBudgets[c.category.id]
              return (
                <div className="row static" key={c.category.id}>
                  <CategoryIcon c={c.category} size={38} />
                  <div className="grow stack" style={{ gap: 6 }}>
                    <div className="hstack spread"><b className="title">{categoryName(c.category)}</b><b>{formatMoney(c.amount, b.currency)}</b></div>
                    <Progress ratio={limit ? c.amount / limit : c.share} />
                  </div>
                </div>
              )
            })}
          </div>
        </div>
      </div>

      <SectionTitle action={monthTxs.length > 0 && <button className="btn text" onClick={() => nav('/activity')}>{t('See all')}</button>}>
        {t('Recent')} · {tn('{0} transaction', '{0} transactions', monthTxs.length)}
      </SectionTitle>
      <div className="card tight">
        {loading ? <p className="muted" style={{ padding: 14 }}>{t('Loading…')}</p>
          : monthTxs.length === 0 ? (
            <Empty emoji="🧾" title={t('Nothing here yet')} text={month === currentMonth() ? t('Add your first expense for this month.') : t('No transactions in this month.')}>
              {canAddAnything(b, uid) && <button className="btn" onClick={() => nav('/add')}>{t('Add expense')}</button>}
            </Empty>
          ) : <TxList b={b} txs={monthTxs.slice(0, 8)} />}
      </div>

      {sheet === 'switch' && <BookSwitcher onClose={() => setSheet(null)} onCreate={() => setSheet('create')} onJoin={() => setSheet('join')} />}
      {sheet === 'create' && <BookEditor title={t('New book')} confirmLabel={t('Create book')} showType showInvites onConfirm={createBook} onClose={() => setSheet(null)} />}
      {sheet === 'join' && <JoinBookSheet onClose={() => setSheet(null)} />}
    </div>
  )
}

/** Transactions grouped by day, newest first. */
export function TxList({ b, txs }: { b: Book; txs: Transaction[] }) {
  const nav = useNavigate()
  const days = new Map<string, Transaction[]>()
  txs.forEach((t) => days.set(t.date, [...(days.get(t.date) ?? []), t]))
  return (
    <div className="list">
      {[...days.entries()].map(([day, list]) => {
        const spent = list.filter((t) => t.type === 'expense').reduce((a, t) => a + t.amount, 0)
        return (
          <div key={day}>
            <div className="day-head"><span>{friendlyLabel(day)}</span>{spent > 0 && <span>{signed('−', spent, b.currency)}</span>}</div>
            {list.map((t) => <TxRow key={t.id} b={b} t={t} onClick={() => nav(`/tx/${t.id}`)} />)}
          </div>
        )
      })}
    </div>
  )
}

function DailyChart({ b, txs, month }: { b: Book; txs: Transaction[]; month: string }) {
  const days = dailyExpenses(txs, month)
  const max = Math.max(...days, 1)
  const today = month === currentMonth() ? dayOfMonth(todayIso()) : -1
  const total = days.reduce((a, x) => a + x, 0)
  const elapsed = today > 0 ? today : days.length
  return (
    <div className="stack" style={{ gap: 10 }}>
      <div className="hstack spread">
        <span className="muted" style={{ fontSize: 13 }}>{t('Average {0} / day', formatMoney(total / elapsed, b.currency))}</span>
        <span className="muted" style={{ fontSize: 13 }}>{t('Peak {0}', formatMoney(max === 1 && total === 0 ? 0 : max, b.currency))}</span>
      </div>
      <div className="chart-bars" role="img" aria-label={t('Spending by day this month')}>
        {days.map((v, i) => (
          <div key={i} className={i + 1 === today ? 'today' : ''} style={{ height: `${(v / max) * 100}%` }}
            title={t('Day {0}: {1}', i + 1, formatMoney(v, b.currency))} />
        ))}
      </div>
      <div className="hstack spread muted" style={{ fontSize: 11 }}><span>{localDigits(1)}</span><span>{localDigits(Math.ceil(days.length / 2))}</span><span>{localDigits(days.length)}</span></div>
    </div>
  )
}

/** One line about the book's tasks, opening the Tasks screen. */
function TasksCard() {
  const { tasks } = useApp()
  const nav = useNavigate()
  const list = tasks ?? []
  const c = taskCounts(list, todayIso(), localFirstDay())
  const sub = list.length === 0 ? t('Plan to-dos with everyone in this book')
    : c.open === 0 ? t('All done')
    : [t('{0} open', c.open), c.dueToday ? t('{0} due today', c.dueToday) : ''].filter(Boolean).join(' · ')
  return (
    <button className="card row" onClick={() => nav('/tasks')} style={{ padding: 16 }}>
      <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><ListChecks size={20} /></span>
      <span className="grow">
        <span className="title" style={{ display: 'block' }}>{t('Tasks')}</span>
        <span className="sub" style={{ display: 'block' }}>{sub}</span>
      </span>
      {c.overdue > 0 && <span className="amt expense">{t('{0} overdue', c.overdue)}</span>}
    </button>
  )
}
