import { Check, Plus, Users, Wallet, X, UserPlus } from 'lucide-react'
import { useRef, useState } from 'react'
import { CURRENCIES } from '../../core/format'
import { memberName, type Book } from '../../core/models'
import { DEFAULT_ACCESS, type Access } from '../../core/roles'
import { useApp } from '../../state/app'
import { RoleChip, Sheet } from '../components/ui'
import { RoleSheet } from './RoleSheet'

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
      <RoleSheet title="Choose a role" subtitle={editing === -1 ? (email || 'Next invite') : invites[editing][0]}
        initial={current} confirmLabel="Invite" onClose={() => setEditing(null)}
        onConfirm={(a) => editing === -1 ? setNextAccess(a) : setInvites(invites.map((x, i) => (i === editing ? [x[0], a] : x)))} />
    )
  }

  return (
    <Sheet title={title} onClose={onClose}>
      <form className="stack" style={{ gap: 16 }} onSubmit={(e) => { e.preventDefault(); submit() }}>
        {showType && (
          <div className="grid-2" style={{ gap: 10 }}>
            {[{ on: false, icon: Wallet, t: 'Everyday', d: 'Household spending and income.' },
              { on: true, icon: Users, t: 'Split expenses', d: 'Trips and groups: who paid, who owes.' }].map((o) => (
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
        <label className="field"><span>Name</span>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder={split ? 'Sylhet trip' : 'Family expenses'} maxLength={60} required />
        </label>
        <div className="field"><span>Icon</span>
          <div className="emoji-grid">
            {BOOK_EMOJIS.map((e) => <button type="button" key={e} className={emoji === e ? 'on' : ''} onClick={() => setEmoji(e)} aria-label={`Icon ${e}`} aria-pressed={emoji === e}>{e}</button>)}
          </div>
        </div>
        <label className="field"><span>Currency</span>
          <select className="input" value={currency} onChange={(e) => setCurrency(e.target.value)}>
            {CURRENCIES.map((c) => <option key={c.code} value={c.code}>{c.symbol} · {c.name} ({c.code})</option>)}
          </select>
        </label>

        {showInvites && (
          <div className="field">
            <span>Invite people (optional)</span>
            <div className="hstack">
              <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="name@gmail.com"
                onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); add() } }} />
              <button type="button" className="btn tonal" onClick={add} disabled={!valid}><Plus size={18} />Add</button>
            </div>
            <div className="hstack hint">as <RoleChip access={nextAccess} onClick={() => setEditing(-1)} /></div>
            {invites.length > 0 && (
              <div className="list">
                {invites.map(([e, a], i) => (
                  <div className="row static" key={e} style={{ padding: '6px 4px' }}>
                    <UserPlus size={18} className="muted" />
                    <span className="grow title" style={{ fontWeight: 500 }}>{e}</span>
                    <RoleChip access={a} onClick={() => setEditing(i)} />
                    <button type="button" className="icon-btn" onClick={() => setInvites(invites.filter((_, j) => j !== i))} aria-label={`Remove ${e}`}><X size={18} /></button>
                  </div>
                ))}
              </div>
            )}
            <span className="hint">They'll see the invite when they sign in with that email.</span>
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
    <Sheet title="Join a book" subtitle="Enter the 6-character invite code someone shared with you." onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); if (code.length === 6) joinWithCode(code, onClose) }}>
        <div className="code-box">
          {chars.map((c, i) => (
            <input key={i} ref={(el) => { refs.current[i] = el }} value={c} inputMode="text" autoComplete="off" maxLength={6}
              aria-label={`Character ${i + 1}`} onChange={(e) => set(i, e.target.value)}
              onKeyDown={(e) => { if (e.key === 'Backspace' && !c && i > 0) refs.current[i - 1]?.focus() }} />
          ))}
        </div>
        <button className="btn block" type="submit" disabled={code.length !== 6}>Join book</button>
      </form>
    </Sheet>
  )
}

export function BookSwitcher({ onClose, onCreate, onJoin }: { onClose: () => void; onCreate: () => void; onJoin: () => void }) {
  const { books, book, selectBook, invites, acceptInvite, declineInvite } = useApp()
  return (
    <Sheet title="Your books" onClose={onClose}>
      {invites.map((b) => <InviteCard key={b.id} b={b} onAccept={() => { acceptInvite(b); onClose() }} onDecline={() => declineInvite(b)} />)}
      <div className="list">
        {(books ?? []).map((b) => (
          <button key={b.id} className="row" onClick={() => { selectBook(b.id); onClose() }} aria-current={b.id === book?.id}>
            <span className="cat-icon" style={{ background: 'var(--surface-2)', fontSize: 20 }}>{b.emoji}</span>
            <span className="grow">
              <span className="title" style={{ display: 'block' }}>{b.name}</span>
              <span className="sub" style={{ display: 'block' }}>
                {b.memberIds.length} member{b.memberIds.length > 1 ? 's' : ''} · {b.currency}{b.splitMode ? ' · Split' : ''}
              </span>
            </span>
            {b.id === book?.id && <Check size={20} color="var(--primary)" />}
          </button>
        ))}
      </div>
      <div className="hstack">
        <button className="btn grow" onClick={() => { onClose(); onCreate() }}><Plus size={18} />New book</button>
        <button className="btn tonal grow" onClick={() => { onClose(); onJoin() }}><UserPlus size={18} />Join</button>
      </div>
    </Sheet>
  )
}

export function InviteCard({ b, onAccept, onDecline }: { b: Book; onAccept: () => void; onDecline: () => void }) {
  return (
    <div className="card flat stack" style={{ background: 'color-mix(in srgb, var(--primary) 9%, var(--surface))', gap: 8 }}>
      <b>{b.emoji} You're invited to “{b.name}”</b>
      <span className="hint">{memberName(b, b.ownerId)} wants to share expenses with you.</span>
      <div className="hstack" style={{ justifyContent: 'flex-end' }}>
        <button className="btn text" onClick={onDecline}>Decline</button>
        <button className="btn sm" onClick={onAccept}>Join</button>
      </div>
    </div>
  )
}
