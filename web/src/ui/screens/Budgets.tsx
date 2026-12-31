import { ArrowLeft, Target } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { budgetStatus, byCategory } from '../../core/analytics'
import { EXPENSE_CATEGORIES, categoryName } from '../../core/categories'
import { monthLabel } from '../../core/dates'
import { amountInput, formatMoney, parseAmount } from '../../core/format'
import { can, categories } from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { CategoryIcon, MonthSwitcher, Progress, SectionTitle, Sheet } from '../components/ui'
import { t } from '../../core/i18n'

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
        <button className="icon-btn" onClick={() => nav(-1)} aria-label={t('Back')}><ArrowLeft size={22} /></button>
        <h1>{t('Budgets')}</h1>
        <MonthSwitcher />
      </header>
      {!canEdit && <div className="banner">{t('Only people who can manage the book can change budgets.')}</div>}

      <SectionTitle>{t('Overall')} · {monthLabel(month)}</SectionTitle>
      <button className="card row" disabled={!canEdit} style={{ padding: 18, cursor: canEdit ? 'pointer' : 'default' }}
        onClick={() => edit({ label: t('Monthly budget'), current: b.monthlyBudget || null, onSave: (v) => setMonthlyBudget(v ?? 0) })}>
        <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><Target size={22} /></span>
        {b.monthlyBudget > 0 ? (
          <div className="grow stack" style={{ gap: 6 }}>
            <div className="hstack spread"><b>{formatMoney(overall.spent, b.currency)}</b><span className="hint">{t('of {0}', formatMoney(b.monthlyBudget, b.currency))}</span></div>
            <Progress ratio={overall.ratio} />
            <span className="hint">{overall.remaining >= 0 ? t('{0} left', formatMoney(overall.remaining, b.currency)) : t('{0} over budget', formatMoney(-overall.remaining, b.currency))}</span>
          </div>
        ) : (
          <div className="grow"><b style={{ display: 'block' }}>{t('Set a monthly budget')}</b><span className="hint">{t('Choose a spending limit for the whole book.')}</span></div>
        )}
      </button>

      <SectionTitle>{t('By category')}</SectionTitle>
      <div className="card tight">
        {[...cats, ...(cats.some((c) => c.id === 'other') ? [] : [EXPENSE_CATEGORIES.at(-1)!])].map((c) => {
          const limit = b.categoryBudgets[c.id]
          const s = spent.get(c.id) ?? 0
          return (
            <button key={c.id} className="row" disabled={!canEdit} style={{ cursor: canEdit ? 'pointer' : 'default' }}
              onClick={() => edit({ label: categoryName(c), current: limit ?? null, onSave: (v) => setCategoryBudget(c.id, v) })}>
              <CategoryIcon c={c} size={38} />
              <div className="grow stack" style={{ gap: 5 }}>
                <div className="hstack spread"><b className="title">{categoryName(c)}</b><span>{formatMoney(s, b.currency)}{limit ? <span className="hint"> / {formatMoney(limit, b.currency)}</span> : null}</span></div>
                {limit ? <Progress ratio={s / limit} /> : <span className="hint">{canEdit ? t('No limit · tap to set') : t('No limit')}</span>}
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
    <Sheet title={e.label} subtitle={t('Alerts fire at 80% and 100% of the limit.')} onClose={onClose}>
      <form className="stack" onSubmit={(ev) => { ev.preventDefault(); e.onSave(value); onClose() }}>
        <label className="field"><span>{t('Monthly limit ({0})', currency)}</span>
          <input className="input amount" inputMode="decimal" value={text} onChange={(x) => setText(amountInput(x.target.value))} placeholder="0" />
        </label>
        <div className="sheet-actions">
          {e.current && <button type="button" className="btn danger text" onClick={() => { e.onSave(null); onClose() }}>{t('Remove limit')}</button>}
          <span className="grow" />
          <button type="button" className="btn text" onClick={onClose}>{t('Cancel')}</button>
          <button className="btn" type="submit" disabled={!value}>{t('Save')}</button>
        </div>
      </form>
    </Sheet>
  )
}
