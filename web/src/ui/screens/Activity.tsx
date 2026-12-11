import { Download, Search } from 'lucide-react'
import { useState } from 'react'
import { category, memberName, type TxType } from '../../core/models'
import { formatMoney } from '../../core/format'
import { summary } from '../../core/analytics'
import { useApp, useBook } from '../../state/app'
import { Empty, MonthSwitcher } from '../components/ui'
import { TxList } from './Home'

export default function Activity() {
  const { monthTxs, exportCsv, rangeTxs } = useApp()
  const b = useBook()
  const [q, setQ] = useState('')
  const [type, setType] = useState<TxType | null>(null)
  const [menu, setMenu] = useState(false)

  const needle = q.trim().toLowerCase()
  const list = monthTxs.filter((t) =>
    (!type || t.type === type) &&
    (!needle || [t.title, t.note, category(b, t.categoryId).name, t.createdByName, memberName(b, t.paidBy), t.paymentMethod, String(t.amount)]
      .some((x) => x.toLowerCase().includes(needle))))
  const s = summary(list)

  return (
    <div className="page">
      <header className="topbar wrap">
        <h1>Activity</h1>
        <MonthSwitcher />
        <div style={{ position: 'relative' }}>
          <button className="btn tonal sm" onClick={() => setMenu(!menu)} aria-expanded={menu}><Download size={16} />Export CSV</button>
          {menu && (
            <div className="card stack" style={{ position: 'absolute', right: 0, top: 42, zIndex: 10, padding: 6, gap: 0, minWidth: 220 }} onMouseLeave={() => setMenu(false)}>
              <button className="row" onClick={() => { setMenu(false); exportCsv(false) }}>This month</button>
              <button className="row" onClick={() => { setMenu(false); exportCsv(true) }}>Everything</button>
            </div>
          )}
        </div>
      </header>

      <div className="hstack" style={{ position: 'relative' }}>
        <Search size={18} style={{ position: 'absolute', left: 14 }} className="muted" />
        <input className="input" style={{ paddingLeft: 42 }} value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search title, note, category, person…" aria-label="Search transactions" />
      </div>
      <div className="chips">
        {([[null, 'All'], ['expense', 'Expenses'], ['income', 'Income'], ...(b.splitMode ? [['settlement', 'Settle-ups']] : [])] as [TxType | null, string][]).map(([k, l]) => (
          <button key={l} className={`chip${type === k ? ' on' : ''}`} onClick={() => setType(k)} aria-pressed={type === k}>{l}</button>
        ))}
        <span className="grow" />
        <span className="hint" style={{ alignSelf: 'center' }}>
          {list.length} shown · <span className="income-text">+{formatMoney(s.income, b.currency)}</span> · <span className="expense-text">−{formatMoney(s.expense, b.currency)}</span>
        </span>
      </div>

      <div className="card tight">
        {rangeTxs === null ? <p className="muted" style={{ padding: 14 }}>Loading…</p>
          : list.length === 0 ? <Empty emoji="🔍" title={monthTxs.length ? 'No matches' : 'No transactions this month'} text={monthTxs.length ? 'Try another search or filter.' : undefined} />
          : <TxList b={b} txs={list} />}
      </div>
    </div>
  )
}
