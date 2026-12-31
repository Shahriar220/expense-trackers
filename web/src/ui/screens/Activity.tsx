import { Download, Search } from 'lucide-react'
import { useState } from 'react'
import { categoryName } from '../../core/categories'
import { category, memberName, type TxType } from '../../core/models'
import { signed } from '../../core/format'
import { summary } from '../../core/analytics'
import { useApp, useBook } from '../../state/app'
import { Empty, MonthSwitcher } from '../components/ui'
import { TxList } from './Home'
import { asciiDigits, t } from '../../core/i18n'

export default function Activity() {
  const { monthTxs, exportCsv, rangeTxs } = useApp()
  const b = useBook()
  const [q, setQ] = useState('')
  const [type, setType] = useState<TxType | null>(null)
  const [menu, setMenu] = useState(false)

  const needle = asciiDigits(q.trim().toLowerCase())
  const list = monthTxs.filter((tx) =>
    (!type || tx.type === type) &&
    (!needle || [tx.title, tx.note, category(b, tx.categoryId).name, categoryName(category(b, tx.categoryId)), tx.createdByName,
      memberName(b, tx.paidBy), tx.paymentMethod, t(tx.paymentMethod), String(tx.amount)]
      .some((x) => x.toLowerCase().includes(needle))))
  const s = summary(list)

  return (
    <div className="page">
      <header className="topbar wrap">
        <h1>{t('Activity')}</h1>
        <MonthSwitcher />
        <div style={{ position: 'relative' }}>
          <button className="btn tonal sm" onClick={() => setMenu(!menu)} aria-expanded={menu}><Download size={16} />{t('Export CSV')}</button>
          {menu && (
            <div className="card stack" style={{ position: 'absolute', insetInlineEnd: 0, top: 42, zIndex: 10, padding: 6, gap: 0, minWidth: 220 }} onMouseLeave={() => setMenu(false)}>
              <button className="row" onClick={() => { setMenu(false); exportCsv(false) }}>{t('This month')}</button>
              <button className="row" onClick={() => { setMenu(false); exportCsv(true) }}>{t('Everything')}</button>
            </div>
          )}
        </div>
      </header>

      <div className="hstack" style={{ position: 'relative' }}>
        <Search size={18} style={{ position: 'absolute', insetInlineStart: 14 }} className="muted" />
        <input className="input" style={{ paddingInlineStart: 42 }} value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('Search title, note, category, person…')} aria-label={t('Search transactions')} />
      </div>
      <div className="chips">
        {([[null, t('All')], ['expense', t('Expenses')], ['income', t('Income')], ...(b.splitMode ? [['settlement', t('Settle-ups')]] : [])] as [TxType | null, string][]).map(([k, l]) => (
          <button key={l} className={`chip${type === k ? ' on' : ''}`} onClick={() => setType(k)} aria-pressed={type === k}>{l}</button>
        ))}
        <span className="grow" />
        <span className="hint" style={{ alignSelf: 'center' }}>
          {t('{0} shown', list.length)} · <span className="income-text">{signed('+', s.income, b.currency)}</span> · <span className="expense-text">{signed('−', s.expense, b.currency)}</span>
        </span>
      </div>

      <div className="card tight">
        {rangeTxs === null ? <p className="muted" style={{ padding: 14 }}>{t('Loading…')}</p>
          : list.length === 0 ? <Empty emoji="🔍" title={monthTxs.length ? t('No matches') : t('No transactions this month')} text={monthTxs.length ? t('Try another search or filter.') : undefined} />
          : <TxList b={b} txs={list} />}
      </div>
    </div>
  )
}
