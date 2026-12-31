import { useState } from 'react'
import {
  byCategory, memberShares, monthlyTrend, paymentMethods, projectedSpend, settlementsForShares, summary,
} from '../../core/analytics'
import { categoryName, cssColor } from '../../core/categories'
import { shortMonthLabel } from '../../core/dates'
import { formatCompact, formatMoney } from '../../core/format'
import { memberName } from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { Avatar, CategoryIcon, Empty, MonthSwitcher, Progress, SectionTitle } from '../components/ui'
import { rich } from '../components/rich'
import { localDigits, t, tn } from '../../core/i18n'

export default function Insights() {
  const { monthTxs, rangeTxs, month } = useApp()
  const b = useBook()
  const [type, setType] = useState<'expense' | 'income'>('expense')
  const cats = byCategory(b, monthTxs, type)
  const total = cats.reduce((a, c) => a + c.amount, 0)
  const trend = monthlyTrend(rangeTxs ?? [], month, 6)
  const projected = type === 'expense' ? projectedSpend(monthTxs, month) : null
  const shares = !b.splitMode && b.memberIds.length > 1 ? memberShares(b, monthTxs) : []
  const methods = paymentMethods(monthTxs)

  return (
    <div className="page">
      <header className="topbar wrap"><h1>{t('Insights')}</h1><MonthSwitcher /></header>
      <div className="segmented" style={{ maxWidth: 360 }} role="tablist">
        <button role="tab" aria-selected={type === 'expense'} className={type === 'expense' ? 'on' : ''} onClick={() => setType('expense')}>{t('Spending')}</button>
        <button role="tab" aria-selected={type === 'income'} className={type === 'income' ? 'on' : ''} onClick={() => setType('income')}>{t('Income')}</button>
      </div>

      <div className="grid-2">
        <div className="card stack" style={{ alignItems: 'center' }}>
          {cats.length === 0 ? <Empty emoji="📊" title={type === 'expense' ? t('No spending this month') : t('No income this month')} /> : (
            <>
              <Donut parts={cats.map((c) => ({ value: c.amount, color: cssColor(c.category.color), label: categoryName(c.category) }))}
                center={<><span className="muted" style={{ fontSize: 12 }}>{t('Total')}</span><b style={{ fontSize: 20 }}>{formatMoney(total, b.currency)}</b></>} />
              {projected !== null && (
                <p className="hint">{rich("At this pace you'll spend about {0} this month.", <b>{formatMoney(projected, b.currency)}</b>)}</p>
              )}
            </>
          )}
        </div>
        <div className="card tight">
          {cats.map((c) => (
            <div className="row static" key={c.category.id}>
              <CategoryIcon c={c.category} size={38} />
              <div className="grow stack" style={{ gap: 5 }}>
                <div className="hstack spread"><b className="title">{categoryName(c.category)}</b><b>{formatMoney(c.amount, b.currency)}</b></div>
                <div className="hstack spread hint"><span>{tn('{0} transaction', '{0} transactions', c.count)}</span><span>{localDigits((c.share * 100).toFixed(1))}%</span></div>
                <Progress ratio={c.share} />
              </div>
            </div>
          ))}
        </div>
      </div>

      <SectionTitle>{t('Last 6 months')}</SectionTitle>
      <div className="card">
        <Trend data={trend.map(([m, s]) => ({ label: shortMonthLabel(m), income: s.income, expense: s.expense, current: m === month }))} currency={b.currency} />
      </div>

      <div className="grid-2">
        {shares.length > 0 && (
          <div className="stack">
            <SectionTitle>{t('Who paid')}</SectionTitle>
            <div className="card tight">
              {shares.map((s) => (
                <div className="row static" key={s.uid}>
                  <Avatar name={s.name} id={s.uid} photo={b.members[s.uid]?.photoUrl} />
                  <div className="grow">
                    <b className="title" style={{ display: 'block' }}>{s.name}</b>
                    <span className="sub" style={{ display: 'block' }}>{t('Paid {0} · share {1}', formatMoney(s.paid, b.currency), formatMoney(s.fairShare, b.currency))}</span>
                  </div>
                  <span className={`amt ${s.balance >= 0 ? 'income' : 'expense'}`}>{formatMoney(s.balance, b.currency)}</span>
                </div>
              ))}
              {settlementsForShares(shares).map((x, i) => (
                <div key={i} className="banner" style={{ margin: 8 }}>
                  {rich('To split equally: {0} pays {1} {2}', <b>{memberName(b, x.fromUid)}</b>, <b>{memberName(b, x.toUid)}</b>, formatMoney(x.amount, b.currency))}
                </div>
              ))}
            </div>
          </div>
        )}
        {methods.length > 0 && (
          <div className="stack">
            <SectionTitle>{t('By payment method')}</SectionTitle>
            <div className="card stack">
              {methods.map(([m, v]) => (
                <div key={m} className="stack" style={{ gap: 6 }}>
                  <div className="hstack spread"><span>{t(m)}</span><b>{formatMoney(v, b.currency)}</b></div>
                  <Progress ratio={v / summary(monthTxs).expense} />
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  )
}

function Donut({ parts, center }: { parts: { value: number; color: string; label: string }[]; center: React.ReactNode }) {
  const total = parts.reduce((a, p) => a + p.value, 0) || 1
  const r = 70, c = 2 * Math.PI * r
  let offset = 0
  return (
    <div style={{ position: 'relative', width: 200, height: 200 }}>
      <svg viewBox="0 0 200 200" width="200" height="200" role="img" aria-label={parts.map((p) => `${p.label} ${Math.round((p.value / total) * 100)}%`).join(', ')}>
        <circle cx="100" cy="100" r={r} fill="none" stroke="var(--surface-2)" strokeWidth="26" />
        {parts.map((p, i) => {
          const len = (p.value / total) * c
          const gap = parts.length > 1 ? Math.min(3, len / 3) : 0
          const el = (
            <circle key={i} cx="100" cy="100" r={r} fill="none" stroke={p.color} strokeWidth="26" strokeLinecap="butt"
              strokeDasharray={`${Math.max(0, len - gap)} ${c}`} strokeDashoffset={-offset} transform="rotate(-90 100 100)">
              <title>{p.label}</title>
            </circle>
          )
          offset += len
          return el
        })}
      </svg>
      <div style={{ position: 'absolute', inset: 0, display: 'grid', placeContent: 'center', textAlign: 'center' }}>{center}</div>
    </div>
  )
}

function Trend({ data, currency }: { data: { label: string; income: number; expense: number; current: boolean }[]; currency: string }) {
  const max = Math.max(1, ...data.flatMap((d) => [d.income, d.expense]))
  return (
    <div className="stack" style={{ gap: 8 }}>
      <div className="hstack hint" style={{ gap: 16 }}>
        <span className="hstack" style={{ gap: 6 }}><i className="legend-dot" style={{ background: 'var(--income)' }} />{t('Income')}</span>
        <span className="hstack" style={{ gap: 6 }}><i className="legend-dot" style={{ background: 'var(--expense)' }} />{t('Spent')}</span>
        <span className="grow" /><span>{t('max {0}', formatCompact(max))}</span>
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: `repeat(${data.length}, 1fr)`, gap: 10, alignItems: 'end', height: 160 }}>
        {data.map((d) => (
          <div key={d.label} style={{ display: 'flex', gap: 3, alignItems: 'flex-end', height: '100%', justifyContent: 'center' }}
            title={t('{0}: income {1}, spent {2}', d.label, formatMoney(d.income, currency), formatMoney(d.expense, currency))}>
            <div style={{ width: '36%', maxWidth: 22, height: `${(d.income / max) * 100}%`, minHeight: 2, background: 'var(--income)', borderRadius: '5px 5px 2px 2px', opacity: d.current ? 1 : 0.55 }} />
            <div style={{ width: '36%', maxWidth: 22, height: `${(d.expense / max) * 100}%`, minHeight: 2, background: 'var(--expense)', borderRadius: '5px 5px 2px 2px', opacity: d.current ? 1 : 0.55 }} />
          </div>
        ))}
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: `repeat(${data.length}, 1fr)`, gap: 10 }}>
        {data.map((d) => <span key={d.label} className="hint" style={{ textAlign: 'center', fontWeight: d.current ? 800 : 500 }}>{d.label}</span>)}
      </div>
    </div>
  )
}
