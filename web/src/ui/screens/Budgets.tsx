import { ArrowLeft, Target } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { budgetStatus, byCategory } from '../../core/analytics'
import { EXPENSE_CATEGORIES } from '../../core/categories'
import { monthLabel } from '../../core/dates'
import { formatMoney, parseAmount } from '../../core/format'
import { can, categories } from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { CategoryIcon, MonthSwitcher, Progress, SectionTitle, Sheet } from '../components/ui'

interface Editing { label: string; current: number | null; onSave: (v: number | null) => void }

export default function Budgets() {
  const { monthTxs, month, uid, setMonthlyBudget, setCategoryBudget } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const [editing, setEditing] = useState<Editing | null>(null)
  const canEdit = can(b, uid, 'manageBook')
  const overall = budgetStatus(b, monthTxs)
  const spent = new Map(byCategory(b, monthTxs).map((c) => [c.category.id, c.amount]))
  const cats = categories(b).filter((c) => !c.forIncome)
    .sort((x, y) => Number(y.id in b.categoryBudgets) - Number(x.id in b.categoryBudgets) || (spent.get(y.id) ?? 0) - (spent.get(x.id) ?? 0))
  const edit = (e: Editing) => (canEdit ? setEditing(e) : undefined)

  return (
    <div className="page narrow">
      <header className="topbar wrap">
        <button className="icon-btn" onClick={() => nav(-1)} aria-label="Back"><ArrowLeft size={22} /></button>
        <h1>Budgets</h1>
        <MonthSwitcher />
      </header>
      {!canEdit && <div className="banner">Only people who can manage the book can change budgets.</div>}

      <SectionTitle>Overall · {monthLabel(month)}</SectionTitle>
      <button className="card row" disabled={!canEdit} style={{ padding: 18, cursor: canEdit ? 'pointer' : 'default' }}
        onClick={() => edit({ label: 'Monthly budget', current: b.monthlyBudget || null, onSave: (v) => setMonthlyBudget(v ?? 0) })}>
        <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><Target size={22} /></span>
        {b.monthlyBudget > 0 ? (
          <div className="grow stack" style={{ gap: 6 }}>
            <div className="hstack spread"><b>{formatMoney(overall.spent, b.currency)}</b><span className="hint">of {formatMoney(b.monthlyBudget, b.currency)}</span></div>
            <Progress ratio={overall.ratio} />
            <span className="hint">{overall.remaining >= 0 ? `${formatMoney(overall.remaining, b.currency)} left` : `${formatMoney(-overall.remaining, b.currency)} over budget`}</span>
          </div>
        ) : (
          <div className="grow"><b style={{ display: 'block' }}>Set a monthly budget</b><span className="hint">Choose a spending limit for the whole book.</span></div>
        )}
      </button>

      <SectionTitle>By category</SectionTitle>
      <div className="card tight">
        {[...cats, ...(cats.some((c) => c.id === 'other') ? [] : [EXPENSE_CATEGORIES.at(-1)!])].map((c) => {
          const limit = b.categoryBudgets[c.id]
          const s = spent.get(c.id) ?? 0
          return (
            <button key={c.id} className="row" disabled={!canEdit} style={{ cursor: canEdit ? 'pointer' : 'default' }}
              onClick={() => edit({ label: c.name, current: limit ?? null, onSave: (v) => setCategoryBudget(c.id, v) })}>
              <CategoryIcon c={c} size={38} />
              <div className="grow stack" style={{ gap: 5 }}>
                <div className="hstack spread"><b className="title">{c.name}</b><span>{formatMoney(s, b.currency)}{limit ? <span className="hint"> / {formatMoney(limit, b.currency)}</span> : null}</span></div>
                {limit ? <Progress ratio={s / limit} /> : <span className="hint">{canEdit ? 'No limit · tap to set' : 'No limit'}</span>}
              </div>
            </button>
          )
        })}
      </div>

      {editing && <BudgetSheet e={editing} currency={b.currency} onClose={() => setEditing(null)} />}
    </div>
  )
}

function BudgetSheet({ e, currency, onClose }: { e: Editing; currency: string; onClose: () => void }) {
  const [text, setText] = useState(e.current ? String(e.current) : '')
  const value = parseAmount(text)
  return (
    <Sheet title={e.label} subtitle="Alerts fire at 80% and 100% of the limit." onClose={onClose}>
      <form className="stack" onSubmit={(ev) => { ev.preventDefault(); e.onSave(value); onClose() }}>
        <label className="field"><span>Monthly limit ({currency})</span>
          <input className="input amount" inputMode="decimal" value={text} onChange={(x) => setText(x.target.value.replace(/[^0-9.,]/g, ''))} placeholder="0" />
        </label>
        <div className="sheet-actions">
          {e.current && <button type="button" className="btn danger text" onClick={() => { e.onSave(null); onClose() }}>Remove limit</button>}
          <span className="grow" />
          <button type="button" className="btn text" onClick={onClose}>Cancel</button>
          <button className="btn" type="submit" disabled={!value}>Save</button>
        </div>
      </form>
    </Sheet>
  )
}
