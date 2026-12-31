import { HandCoins, UserPlus, X } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { settlementsFor, type Settlement } from '../../core/analytics'
import { amountInput, formatMoney, parseAmount, signed } from '../../core/format'
import { PAYMENT_METHODS, can, canAdd, memberName, people as bookPeople } from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { Avatar, Confirm, Empty, SectionTitle, Sheet, TxRow } from '../components/ui'
import { rich } from '../components/rich'
import { t, tn } from '../../core/i18n'

export default function Balances() {
  const { balances, allTxs, uid, addGuest, removeGuest } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const [settle, setSettle] = useState<Settlement | null>(null)
  const [addPerson, setAddPerson] = useState(false)
  const [remove, setRemove] = useState<string | null>(null)
  const me = uid ?? ''
  const canSettle = canAdd(b, me, 'expense')
  const canPeople = can(b, me, 'manageBook')

  if (!b.splitMode) return <div className="page narrow"><Empty emoji="⚖️" title={t('Not a split book')} text={t('Turn on split expenses for this book in More → Book settings.')} /></div>
  if (allTxs === null) return null

  const plan = settlementsFor(balances)
  const payments = allTxs.filter((t) => t.type === 'settlement').slice(0, 10)
  const mine = balances.find((x) => x.id === me)

  return (
    <div className="page">
      <header className="topbar"><h1>{t('Balances')}</h1></header>

      <section className="hero">
        <div className="label">{b.emoji} {b.name}</div>
        <div className="big" style={{ marginBottom: 4 }}>
          {!mine || Math.abs(mine.net) < 0.01 ? t('All settled up') : mine.net > 0 ? t("You're owed {0}", formatMoney(mine.net, b.currency)) : t('You owe {0}', formatMoney(-mine.net, b.currency))}
        </div>
        <div className="label">{plan.length ? tn('{0} payment settles everyone', '{0} payments settle everyone', plan.length) : t('Nobody owes anything')}</div>
      </section>

      <div className="grid-2">
        <div className="stack">
          <SectionTitle>{t('Settle up')}</SectionTitle>
          <div className="card tight">
            {plan.length === 0 ? <Empty emoji="🎉" title={t('Everyone is even')} /> : plan.map((s, i) => {
              const involvesMe = s.fromUid === me || s.toUid === me
              return (
                <div className="row static" key={i}>
                  <Avatar name={memberName(b, s.fromUid)} id={s.fromUid} photo={b.members[s.fromUid]?.photoUrl} small />
                  <div className="grow">
                    <span className="title" style={{ display: 'block', whiteSpace: 'normal' }}>
                      {s.fromUid === me ? rich('You pay {0}', <b>{memberName(b, s.toUid)}</b>)
                        : s.toUid === me ? rich('{0} pays you', <b>{memberName(b, s.fromUid)}</b>)
                          : rich('{0} pays {1}', <b>{memberName(b, s.fromUid)}</b>, <b>{memberName(b, s.toUid)}</b>)}
                    </span>
                    <span className="sub" style={{ display: 'block' }}>{formatMoney(s.amount, b.currency)}</span>
                  </div>
                  {canSettle && <button className={`btn sm${involvesMe ? '' : ' tonal'}`} onClick={() => setSettle(s)}>{t('Settle')}</button>}
                </div>
              )
            })}
          </div>
          {canSettle && (
            <button className="btn outline" onClick={() => setSettle({ fromUid: me, toUid: bookPeople(b).find((p) => p.id !== me)?.id ?? me, amount: 0 })}>
              <HandCoins size={18} />{t('Record a payment')}
            </button>
          )}
        </div>

        <div className="stack">
          <SectionTitle action={canPeople && <button className="btn text" onClick={() => setAddPerson(true)}><UserPlus size={16} />{t('Add person')}</button>}>{t('Everyone')}</SectionTitle>
          <div className="card tight">
            {balances.map((p) => (
              <div className="row static" key={p.id}>
                <Avatar name={p.name} id={p.id} photo={b.members[p.id]?.photoUrl} />
                <div className="grow">
                  <b className="title" style={{ display: 'block' }}>{p.id === me ? t('{0} (you)', p.name) : p.name}{p.isGuest && <span className="badge" style={{ marginInlineStart: 6 }}>{t('Guest')}</span>}</b>
                  <span className="sub" style={{ display: 'block' }}>{t('Paid {0} · share {1}', formatMoney(p.paid, b.currency), formatMoney(p.share, b.currency))}</span>
                </div>
                <span className={`amt ${p.net > 0.009 ? 'income' : p.net < -0.009 ? 'expense' : ''}`}>
                  {Math.abs(p.net) < 0.01 ? t('Settled') : p.net > 0 ? signed('+', p.net, b.currency) : formatMoney(p.net, b.currency)}
                </span>
                {p.isGuest && canPeople && <button className="icon-btn" onClick={() => setRemove(p.id)} aria-label={t('Remove {0}', p.name)}><X size={18} /></button>}
              </div>
            ))}
          </div>
          <p className="hint" style={{ margin: '0 6px' }}>{t('Guests are people without the app, such as trip friends. Only members can sign in.')}</p>
        </div>
      </div>

      {payments.length > 0 && (
        <>
          <SectionTitle>{t('Recent payments')}</SectionTitle>
          <div className="card tight">{payments.map((t) => <TxRow key={t.id} b={b} t={t} onClick={() => nav(`/tx/${t.id}`)} />)}</div>
        </>
      )}

      {settle && <SettleSheet initial={settle} onClose={() => setSettle(null)} />}
      {addPerson && <AddPersonSheet onAdd={addGuest} onClose={() => setAddPerson(false)} />}
      {remove && <Confirm title={t('Remove {0}?', memberName(b, remove))} text={t("They'll no longer appear in new splits. You can only remove people who aren't part of any expense.")} confirm={t('Remove')} danger onConfirm={() => removeGuest(remove)} onClose={() => setRemove(null)} />}
    </div>
  )
}

function SettleSheet({ initial, onClose }: { initial: Settlement; onClose: () => void }) {
  const { recordSettlement, uid } = useApp()
  const b = useBook()
  const people = bookPeople(b)
  const [from, setFrom] = useState(initial.fromUid)
  const [to, setTo] = useState(initial.toUid)
  const [amount, setAmount] = useState(initial.amount ? String(initial.amount) : '')
  const [method, setMethod] = useState(PAYMENT_METHODS[0])
  const [note, setNote] = useState('')
  const value = parseAmount(amount)
  const name = (id: string) => (id === uid ? t('You') : memberName(b, id))
  return (
    <Sheet title={t('Record a payment')} subtitle={t('Money one person paid another to square up.')} onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); if (value && from !== to) { recordSettlement(from, to, value, method, note); onClose() } }}>
        <div className="grid-2" style={{ gap: 12 }}>
          <label className="field"><span>{t('From')}</span>
            <select className="input" value={from} onChange={(e) => setFrom(e.target.value)}>{people.map((p) => <option key={p.id} value={p.id}>{name(p.id)}</option>)}</select>
          </label>
          <label className="field"><span>{t('To')}</span>
            <select className="input" value={to} onChange={(e) => setTo(e.target.value)}>{people.map((p) => <option key={p.id} value={p.id}>{name(p.id)}</option>)}</select>
          </label>
        </div>
        <label className="field"><span>{t('Amount ({0})', b.currency)}</span>
          <input className="input amount" inputMode="decimal" value={amount} onChange={(e) => setAmount(amountInput(e.target.value))} autoFocus placeholder="0" />
        </label>
        <div className="chips">{PAYMENT_METHODS.map((m) => <button type="button" key={m} className={`chip${method === m ? ' on' : ''}`} onClick={() => setMethod(m)}>{t(m)}</button>)}</div>
        <label className="field"><span>{t('Note')}</span><input className="input" value={note} onChange={(e) => setNote(e.target.value)} placeholder={t('Optional')} maxLength={500} /></label>
        {from === to && <p className="error-text">{t('Pick two different people.')}</p>}
        <button className="btn block" type="submit" disabled={!value || from === to}>
          {value && from !== to ? from === uid ? t('You paid {0} {1}', name(to), formatMoney(value, b.currency))
            : to === uid ? t('{0} paid you {1}', name(from), formatMoney(value, b.currency))
              : t('{0} paid {1} {2}', name(from), name(to), formatMoney(value, b.currency)) : t('Record payment')}
        </button>
      </form>
    </Sheet>
  )
}

function AddPersonSheet({ onAdd, onClose }: { onAdd: (name: string) => void; onClose: () => void }) {
  const [name, setName] = useState('')
  return (
    <Sheet title={t('Add a person')} subtitle={t('Someone without the app, like a friend on the trip.')} onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); if (name.trim()) { onAdd(name.trim()); onClose() } }}>
        <label className="field"><span>{t('Name')}</span><input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={40} required /></label>
        <button className="btn block" type="submit" disabled={!name.trim()}>{t('Add')}</button>
      </form>
    </Sheet>
  )
}
