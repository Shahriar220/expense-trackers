import { ArrowLeft, Plus } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { addDays, fullLabel, todayIso } from '../../core/dates'
import { formatMoney, parseAmount } from '../../core/format'
import {
  FREQUENCIES, PAYMENT_METHODS, can, categories, category, nextDate, type Frequency, type RecurringRule, type TxType,
} from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { CategoryIcon, Confirm, Empty, Sheet, Switch } from '../components/ui'

export default function Recurring() {
  const { rules, uid, saveRule } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const [editing, setEditing] = useState<RecurringRule | 'new' | null>(null)
  const canEdit = can(b, uid, 'manageBook')

  return (
    <div className="page narrow">
      <header className="topbar">
        <button className="icon-btn" onClick={() => nav(-1)} aria-label="Back"><ArrowLeft size={22} /></button>
        <h1>Recurring</h1>
        {canEdit && <button className="btn sm" onClick={() => setEditing('new')}><Plus size={16} />Add</button>}
      </header>
      <p className="hint" style={{ margin: '0 4px' }}>Rent, salary and bills get added on their date automatically, from whichever device opens the book first.</p>
      <div className="card tight">
        {rules.length === 0 ? <Empty emoji="🔁" title="No recurring transactions" text="Add rent, salary or subscriptions once and they're filled in for you." /> : rules.map((r) => (
          <div key={r.id} className="row static" style={{ opacity: r.active ? 1 : 0.55 }}>
            <CategoryIcon c={category(b, r.categoryId)} size={38} />
            <button className="grow" style={{ background: 'none', border: 0, textAlign: 'left', cursor: canEdit ? 'pointer' : 'default', padding: 0 }} onClick={() => canEdit && setEditing(r)} disabled={!canEdit}>
              <b className="title" style={{ display: 'block' }}>{r.title}</b>
              <span className="sub" style={{ display: 'block' }}>{FREQUENCIES.find((f) => f.key === r.frequency)?.label} · next {fullLabel(r.nextDate)}</span>
            </button>
            <span className={`amt ${r.type === 'income' ? 'income' : 'expense'}`}>{formatMoney(r.amount, b.currency)}</span>
            {canEdit && <Switch checked={r.active} onChange={(v) => saveRule({ ...r, active: v })} label={`${r.title} active`} />}
          </div>
        ))}
      </div>
      {editing && <RuleSheet initial={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
    </div>
  )
}

function RuleSheet({ initial, onClose }: { initial: RecurringRule | null; onClose: () => void }) {
  const { saveRule, deleteRule, uid } = useApp()
  const b = useBook()
  const [type, setType] = useState<TxType>(initial?.type ?? 'expense')
  const [title, setTitle] = useState(initial?.title ?? '')
  const [amount, setAmount] = useState(initial ? String(initial.amount) : '')
  const [cat, setCat] = useState(initial?.categoryId ?? 'bills')
  const [freq, setFreq] = useState<Frequency>(initial?.frequency ?? 'monthly')
  const [method, setMethod] = useState(initial?.paymentMethod ?? PAYMENT_METHODS[0])
  const [start, setStart] = useState<0 | 1 | -1>(0)
  const [active, setActive] = useState(initial?.active ?? true)
  const [confirm, setConfirm] = useState(false)
  const value = parseAmount(amount)
  const cats = categories(b).filter((c) => c.forIncome === (type === 'income'))
  const first = start === 0 ? todayIso() : start === 1 ? addDays(todayIso(), 1) : nextDate(freq, todayIso())

  const submit = () => {
    if (!value || !title.trim()) return
    saveRule({
      id: initial?.id ?? '', title: title.trim(), amount: value, type, categoryId: cat, paymentMethod: method, frequency: freq,
      nextDate: initial ? initial.nextDate : first, active, createdBy: initial?.createdBy ?? uid ?? '',
    })
    onClose()
  }

  return (
    <Sheet title={initial ? 'Edit recurring' : 'New recurring'} onClose={onClose}>
      <form className="stack" style={{ gap: 14 }} onSubmit={(e) => { e.preventDefault(); submit() }}>
        <div className="chips">
          <button type="button" className={`chip${type === 'expense' ? ' on' : ''}`} onClick={() => { setType('expense'); setCat('bills') }}>Expense</button>
          <button type="button" className={`chip${type === 'income' ? ' on' : ''}`} onClick={() => { setType('income'); setCat('salary') }}>Income</button>
        </div>
        <label className="field"><span>Title (e.g. Rent)</span><input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required maxLength={200} /></label>
        <label className="field"><span>Amount ({b.currency})</span><input className="input" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value.replace(/[^0-9.,]/g, ''))} required /></label>
        <div className="field"><span>Category</span>
          <div className="chips">{cats.map((c) => <button type="button" key={c.id} className={`chip${cat === c.id ? ' on' : ''}`} onClick={() => setCat(c.id)}>{c.name}</button>)}</div>
        </div>
        <div className="field"><span>Repeats</span>
          <div className="chips">{FREQUENCIES.map((f) => <button type="button" key={f.key} className={`chip${freq === f.key ? ' on' : ''}`} onClick={() => setFreq(f.key)}>{f.label}</button>)}</div>
        </div>
        <div className="field"><span>Paid with</span>
          <div className="chips">{PAYMENT_METHODS.map((m) => <button type="button" key={m} className={`chip${method === m ? ' on' : ''}`} onClick={() => setMethod(m)}>{m}</button>)}</div>
        </div>
        {!initial ? (
          <div className="field"><span>First one</span>
            <div className="chips">
              {([[0, 'Today'], [1, 'Tomorrow'], [-1, `Next ${freq === 'daily' ? 'day' : freq.replace('ly', '')}`]] as [0 | 1 | -1, string][]).map(([k, l]) =>
                <button type="button" key={k} className={`chip${start === k ? ' on' : ''}`} onClick={() => setStart(k)}>{l}</button>)}
            </div>
          </div>
        ) : (
          <>
            <label className="hstack spread"><b>Active</b><Switch checked={active} onChange={setActive} label="Active" /></label>
            <span className="hint">Next: {fullLabel(initial.nextDate)}</span>
          </>
        )}
        <button className="btn block" type="submit" disabled={!value || !title.trim()}>Save</button>
        {initial && <button type="button" className="btn danger text" onClick={() => setConfirm(true)}>Delete</button>}
      </form>
      {confirm && initial && <Confirm title="Delete this recurring transaction?" text="Entries already added stay." confirm="Delete" danger onConfirm={() => { deleteRule(initial); onClose() }} onClose={() => setConfirm(false)} />}
    </Sheet>
  )
}
