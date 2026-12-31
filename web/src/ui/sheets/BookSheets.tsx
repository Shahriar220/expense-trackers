import { Check, Plus, Users, Wallet, X, UserPlus } from 'lucide-react'
import { useRef, useState } from 'react'
import { CURRENCIES } from '../../core/format'
import { memberName, type Book } from '../../core/models'
import { DEFAULT_ACCESS, type Access } from '../../core/roles'
import { useApp } from '../../state/app'
import { RoleChip, Sheet } from '../components/ui'
import { RoleSheet } from './RoleSheet'
import { rich } from '../components/rich'
import { t, tn } from '../../core/i18n'

export const BOOK_EMOJIS = ['💰', '🏠', '👨‍👩‍👧', '❤️', '✈️', '🛒', '🎓', '💼', '🚗', '🎉', '🐾', '📒', '🍽️', '🏖️', '💍', '👶', '🏥', '🎁']
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function BookEditor({ title, confirmLabel, initial, showType, showInvites, onConfirm, onClose }: {
  title: string; confirmLabel: string
  initial?: { name: string; emoji: string; currency: string; splitMode: boolean }
  showType?: boolean; showInvites?: boolean
  onConfirm: (name: string, emoji: string, currency: string, splitMode: boolean, invites: [string, Access][]) => void
  onClose: () => void
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [emoji, setEmoji] = useState(initial?.emoji ?? BOOK_EMOJIS[0])
  const [currency, setCurrency] = useState(initial?.currency ?? 'BDT')
  const [split, setSplit] = useState(initial?.splitMode ?? false)
  const [invites, setInvites] = useState<[string, Access][]>([])
  const [email, setEmail] = useState('')
  const [nextAccess, setNextAccess] = useState<Access>(DEFAULT_ACCESS)
  const [editing, setEditing] = useState<number | null>(null) // -1: the next invite

  const valid = EMAIL.test(email.trim())
  const add = () => {
    const e = email.trim().toLowerCase()
    if (!EMAIL.test(e) || invites.some(([x]) => x === e)) return
    setInvites([...invites, [e, nextAccess]]); setEmail('')
  }
  const submit = () => {
    if (!name.trim()) return
    // An email typed but not added still counts.
    const pending = valid && !invites.some(([x]) => x === email.trim().toLowerCase()) ? [[email.trim().toLowerCase(), nextAccess] as [string, Access]] : []
    onConfirm(name.trim(), emoji, currency, split, [...invites, ...pending])
    onClose()
  }

  if (editing !== null) {
    const current = editing === -1 ? nextAccess : invites[editing][1]
    return (
      <RoleSheet title={t('Choose a role')} subtitle={editing === -1 ? (email || t('Next invite')) : invites[editing][0]}
        initial={current} confirmLabel="invite" onClose={() => setEditing(null)}
        onConfirm={(a) => editing === -1 ? setNextAccess(a) : setInvites(invites.map((x, i) => (i === editing ? [x[0], a] : x)))} />
    )
  }

  return (
    <Sheet title={title} onClose={onClose}>
      <form className="stack" style={{ gap: 16 }} onSubmit={(e) => { e.preventDefault(); submit() }}>
        {showType && (
          <div className="grid-2" style={{ gap: 10 }}>
            {[{ on: false, icon: Wallet, t: t('Everyday'), d: 'Household spending and income.' },
              { on: true, icon: Users, t: t('Split expenses'), d: 'Trips and groups: who paid, who owes.' }].map((o) => (
              <button type="button" key={o.t} className="row" onClick={() => { setSplit(o.on); if (o.on && emoji === BOOK_EMOJIS[0]) setEmoji('✈️') }}
                style={{ flexDirection: 'column', alignItems: 'flex-start', gap: 6, border: `1.5px solid ${split === o.on ? 'var(--primary)' : 'var(--outline)'}`, background: split === o.on ? 'color-mix(in srgb, var(--primary) 9%, transparent)' : undefined }}
                aria-pressed={split === o.on}>
                <o.icon size={22} color="var(--primary)" />
                <b>{o.t}</b>
                <span className="sub" style={{ whiteSpace: 'normal' }}>{o.d}</span>
              </button>
            ))}
          </div>
        )}
        <label className="field"><span>{t('Name')}</span>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder={split ? t('Sylhet trip') : t('Family expenses')} maxLength={60} required />
        </label>
        <div className="field"><span>{t('Icon')}</span>
          <div className="emoji-grid">
            {BOOK_EMOJIS.map((e) => <button type="button" key={e} className={emoji === e ? 'on' : ''} onClick={() => setEmoji(e)} aria-label={t('Icon {0}', e)} aria-pressed={emoji === e}>{e}</button>)}
          </div>
        </div>
        <label className="field"><span>{t('Currency')}</span>
          <select className="input" value={currency} onChange={(e) => setCurrency(e.target.value)}>
            {CURRENCIES.map((c) => <option key={c.code} value={c.code}>{c.symbol} · {t(c.name)} ({c.code})</option>)}
          </select>
        </label>

        {showInvites && (
          <div className="field">
            <span>{t('Invite people (optional)')}</span>
            <div className="hstack">
              <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="name@gmail.com"
                onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); add() } }} />
              <button type="button" className="btn tonal" onClick={add} disabled={!valid}><Plus size={18} />{t('Add')}</button>
            </div>
            <div className="hstack hint">{rich('as {0}', <RoleChip access={nextAccess} onClick={() => setEditing(-1)} />)}</div>
            {invites.length > 0 && (
              <div className="list">
                {invites.map(([e, a], i) => (
                  <div className="row static" key={e} style={{ padding: '6px 4px' }}>
                    <UserPlus size={18} className="muted" />
                    <span className="grow title" style={{ fontWeight: 500 }}>{e}</span>
                    <RoleChip access={a} onClick={() => setEditing(i)} />
                    <button type="button" className="icon-btn" onClick={() => setInvites(invites.filter((_, j) => j !== i))} aria-label={t('Remove {0}', e)}><X size={18} /></button>
                  </div>
                ))}
              </div>
            )}
            <span className="hint">{t("They'll see the invite when they sign in with that email.")}</span>
          </div>
        )}
        <button className="btn block" type="submit" disabled={!name.trim()}>{confirmLabel}</button>
      </form>
    </Sheet>
  )
}

export function JoinBookSheet({ onClose }: { onClose: () => void }) {
  const { joinWithCode } = useApp()
  const [chars, setChars] = useState<string[]>(Array(6).fill(''))
  const refs = useRef<(HTMLInputElement | null)[]>([])
  const code = chars.join('')
  const set = (i: number, v: string) => {
    let clean = v.toUpperCase().replace(/[^A-Z0-9]/g, '')
    // Typing into a filled box gives two characters: keep the new one, it's not a paste.
    if (clean.length === 2 && chars[i]) clean = clean[0] === chars[i] ? clean[1] : clean[0]
    if (clean.length > 1) { // pasted a whole code
      const next = clean.slice(0, 6).split('')
      setChars([...next, ...Array(6 - next.length).fill('')])
      refs.current[Math.min(next.length, 5)]?.focus()
      return
    }
    const next = [...chars]; next[i] = clean; setChars(next)
    if (clean && i < 5) refs.current[i + 1]?.focus()
  }
  return (
    <Sheet title={t('Join a book')} subtitle={t('Enter the 6-character invite code someone shared with you.')} onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); if (code.length === 6) joinWithCode(code, onClose) }}>
        <div className="code-box">
          {chars.map((c, i) => (
            <input key={i} ref={(el) => { refs.current[i] = el }} value={c} inputMode="text" autoComplete="off" maxLength={6}
              aria-label={t('Character {0}', i + 1)} onChange={(e) => set(i, e.target.value)}
              onKeyDown={(e) => { if (e.key === 'Backspace' && !c && i > 0) refs.current[i - 1]?.focus() }} />
          ))}
        </div>
        <button className="btn block" type="submit" disabled={code.length !== 6}>{t('Join book')}</button>
      </form>
    </Sheet>
  )
}

export function BookSwitcher({ onClose, onCreate, onJoin }: { onClose: () => void; onCreate: () => void; onJoin: () => void }) {
  const { books, book, selectBook, invites, acceptInvite, declineInvite } = useApp()
  return (
    <Sheet title={t('Your books')} onClose={onClose}>
      {invites.map((b) => <InviteCard key={b.id} b={b} onAccept={() => { acceptInvite(b); onClose() }} onDecline={() => declineInvite(b)} />)}
      <ConfirmEmailCard />
      <div className="list">
        {(books ?? []).map((b) => (
          <button key={b.id} className="row" onClick={() => { selectBook(b.id); onClose() }} aria-current={b.id === book?.id}>
            <span className="cat-icon" style={{ background: 'var(--surface-2)', fontSize: 20 }}>{b.emoji}</span>
            <span className="grow">
              <span className="title" style={{ display: 'block' }}>{b.name}</span>
              <span className="sub" style={{ display: 'block' }}>
                {tn('{0} member', '{0} members', b.memberIds.length)} · {b.currency}{b.splitMode ? ` · ${t('Split')}` : ''}
              </span>
            </span>
            {b.id === book?.id && <Check size={20} color="var(--primary)" />}
          </button>
        ))}
      </div>
      <div className="hstack">
        <button className="btn grow" onClick={() => { onClose(); onCreate() }}><Plus size={18} />{t('New book')}</button>
        <button className="btn tonal grow" onClick={() => { onClose(); onJoin() }}><UserPlus size={18} />{t('Join')}</button>
      </div>
    </Sheet>
  )
}

/** Shown until the account's email address is confirmed: email invites stay hidden until then. */
export function ConfirmEmailCard() {
  const { user, emailOk, sendConfirmation, checkConfirmation } = useApp()
  if (emailOk !== false || !user?.email) return null
  return (
    <div className="card flat stack" style={{ background: 'var(--surface-2)', gap: 8, textAlign: 'start' }}>
      <b>{t('Expecting an email invite?')}</b>
      <span className="hint">{t('Confirm that {0} is yours to see invites sent to it. Invite codes work without this.', user.email)}</span>
      <div className="hstack wrap" style={{ justifyContent: 'flex-end' }}>
        <button className="btn text" onClick={checkConfirmation}>{t("I've confirmed it")}</button>
        <button className="btn sm" onClick={sendConfirmation}>{t('Send link')}</button>
      </div>
    </div>
  )
}

export function InviteCard({ b, onAccept, onDecline }: { b: Book; onAccept: () => void; onDecline: () => void }) {
  return (
    <div className="card flat stack" style={{ background: 'color-mix(in srgb, var(--primary) 9%, var(--surface))', gap: 8 }}>
      <b>{b.emoji} {t("You're invited to “{0}”", b.name)}</b>
      <span className="hint">{t('{0} wants to share expenses with you.', memberName(b, b.ownerId))}</span>
      <div className="hstack" style={{ justifyContent: 'flex-end' }}>
        <button className="btn text" onClick={onDecline}>{t('Decline')}</button>
        <button className="btn sm" onClick={onAccept}>{t('Join')}</button>
      </div>
    </div>
  )
}
