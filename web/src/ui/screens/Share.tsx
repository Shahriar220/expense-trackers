import { ArrowLeft, Copy, LogOut, Mail, Pencil, RefreshCw, Share2, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { bookAccess, can, inviteAccess } from '../../core/models'
import { DEFAULT_ACCESS, ROLES, accessSummary, type Access } from '../../core/roles'
import { useApp, useBook } from '../../state/app'
import { Avatar, Confirm, RoleChip, SectionTitle } from '../components/ui'
import { BookEditor } from '../sheets/BookSheets'
import { RoleSheet } from '../sheets/RoleSheet'
import { rich } from '../components/rich'
import { localDigits, t } from '../../core/i18n'

type RoleTarget = { kind: 'new' } | { kind: 'code' } | { kind: 'pending'; email: string } | { kind: 'member'; uid: string }

export default function Share() {
  const app = useApp()
  const b = useBook()
  const nav = useNavigate()
  const me = app.uid ?? ''
  const mine = bookAccess(b, me)
  const canManage = can(b, me, 'manageMembers')
  const isOwner = b.ownerId === me
  const [email, setEmail] = useState('')
  const [inviteAs, setInviteAs] = useState<Access>(DEFAULT_ACCESS)
  const [target, setTarget] = useState<RoleTarget | null>(null)
  const [confirm, setConfirm] = useState<{ title: string; text: string; action: () => void; label: string } | null>(null)
  const [editing, setEditing] = useState(false)
  const validEmail = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())

  const shareText = t('Join my "{0}" expense book. Open Expense Tracker → Join and enter code {1}', b.name, b.inviteCode)
  const copy = async () => { await navigator.clipboard.writeText(b.inviteCode); app.send(t('Invite code copied')) }
  const share = async () => {
    if (navigator.share) await navigator.share({ title: t('Expense Tracker invite'), text: shareText }).catch(() => undefined)
    else { await navigator.clipboard.writeText(shareText); app.send(t('Invite message copied')) }
  }

  const roleSheet = () => {
    if (!target) return null
    const common = { onClose: () => setTarget(null) }
    switch (target.kind) {
      case 'new': return <RoleSheet {...common} title={t('Invite as')} subtitle={email || undefined} initial={inviteAs} confirmLabel="invite" onConfirm={setInviteAs} />
      case 'code': return <RoleSheet {...common} title={t('Role for the invite code')} subtitle={t('Everyone who joins with the code gets this role.')} initial={b.codeAccess} confirmLabel="join" onConfirm={app.setCodeAccess} />
      case 'pending': return <RoleSheet {...common} title={t('Change invite role')} subtitle={target.email} initial={inviteAccess(b, target.email)} confirmLabel="invite" onConfirm={(a) => app.setInviteAccess(target.email, a)} />
      case 'member': return <RoleSheet {...common} title={t("{0}'s role", b.members[target.uid]?.name ?? t('Member'))} initial={bookAccess(b, target.uid)} confirmLabel="save" onConfirm={(a) => app.setMemberAccess(target.uid, a)} />
    }
  }

  return (
    <div className="page narrow">
      <header className="topbar">
        <button className="icon-btn" onClick={() => nav(-1)} aria-label={t('Back')}><ArrowLeft size={22} /></button>
        <h1>{t('Share & members')}</h1>
        {can(b, me, 'manageBook') && <button className="icon-btn" onClick={() => setEditing(true)} aria-label={t('Edit book')}><Pencil size={20} /></button>}
      </header>
      <h2 style={{ fontSize: 22, fontWeight: 800, margin: '0 4px' }}>{b.emoji} {b.name}</h2>

      <div className="card hstack">
        <RoleChip access={mine} />
        <div className="grow"><b style={{ display: 'block' }}>{t('Your role: {0}', t(ROLES[mine.role].label))}</b><span className="hint">{accessSummary(mine)}</span></div>
      </div>

      {canManage && (
        <>
          <SectionTitle>{t('Invite code')}</SectionTitle>
          <div className="card stack" style={{ alignItems: 'center', textAlign: 'center' }}>
            <span className="invite-code" aria-label={t('Invite code {0}', b.inviteCode.split('').join(' '))}>{b.inviteCode}</span>
            <span className="hstack hint wrap" style={{ justifyContent: 'center' }}>{rich('People who join with it become {0}', <RoleChip access={b.codeAccess} onClick={() => setTarget({ kind: 'code' })} />)}</span>
            <div className="hstack wrap" style={{ justifyContent: 'center' }}>
              <button className="btn tonal" onClick={copy}><Copy size={16} />{t('Copy')}</button>
              <button className="btn tonal" onClick={share}><Share2 size={16} />{t('Share')}</button>
              <button className="btn text" onClick={() => setConfirm({ title: t('Make a new code?'), text: t("The old code stops working. People already in the book aren't affected."), label: t('New code'), action: app.regenerateCode })}>
                <RefreshCw size={16} />{t('New code')}
              </button>
            </div>
          </div>

          <SectionTitle>{t('Invite by email')}</SectionTitle>
          <form className="card stack" onSubmit={(e) => { e.preventDefault(); if (validEmail) { app.inviteEmail(email.trim().toLowerCase(), inviteAs); setEmail('') } }}>
            <div className="hstack">
              <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="wife@gmail.com" aria-label={t('Email to invite')} />
              <button className="btn" type="submit" disabled={!validEmail}><Mail size={16} />{t('Invite')}</button>
            </div>
            <span className="hstack hint">{rich('Invite as {0}', <RoleChip access={inviteAs} onClick={() => setTarget({ kind: 'new' })} />)}</span>
            <span className="hint">{t("They'll see the invite after signing in with that email, on the phone or here.")}</span>
          </form>
        </>
      )}

      <SectionTitle>{t('Members')} · {localDigits(b.memberIds.length)}</SectionTitle>
      <div className="card tight">
        {b.memberIds.map((id) => {
          const m = b.members[id]
          const editable = canManage && id !== b.ownerId && id !== me
          return (
            <div className="row static" key={id}>
              <Avatar name={m?.name ?? '?'} id={id} photo={m?.photoUrl} />
              <div className="grow">
                <b className="title" style={{ display: 'block' }}>{m?.name ?? t('Member')}{id === me && ` (${t('you')})`}</b>
                <span className="sub" style={{ display: 'block' }}>{m?.email}</span>
              </div>
              <RoleChip access={bookAccess(b, id)} onClick={editable ? () => setTarget({ kind: 'member', uid: id }) : undefined} />
              {editable && (
                <button className="icon-btn" aria-label={t('Remove {0}', m?.name)} onClick={() => setConfirm({ title: t('Remove {0}?', m?.name), text: t('They lose access to this book. Their past entries stay.'), label: t('Remove'), action: () => app.removeMember(id) })}>
                  <X size={18} />
                </button>
              )}
            </div>
          )
        })}
        {b.invitedEmails.map((e) => (
          <div className="row static" key={e}>
            <span className="avatar" style={{ background: 'var(--surface-3)', color: 'var(--on-2)' }}><Mail size={18} /></span>
            <div className="grow"><span className="title" style={{ display: 'block', fontWeight: 550 }}>{e}</span><span className="sub">{t('Pending')}</span></div>
            <RoleChip access={inviteAccess(b, e)} onClick={canManage ? () => setTarget({ kind: 'pending', email: e }) : undefined} />
            {canManage && <button className="icon-btn" onClick={() => app.cancelInvite(e)} aria-label={t('Cancel invite for {0}', e)}><X size={18} /></button>}
          </div>
        ))}
      </div>

      <div className="card tight">
        {isOwner ? (
          <button className="row" style={{ color: 'var(--expense)' }} onClick={() => setConfirm({ title: t('Delete “{0}”?', b.name), text: t('This permanently deletes the book and every transaction in it, for everyone. It cannot be undone.'), label: t('Delete book'), action: () => { app.deleteBook(); nav('/') } })}>
            <Trash2 size={20} /><b>{t('Delete book')}</b>
          </button>
        ) : (
          <button className="row" style={{ color: 'var(--expense)' }} onClick={() => setConfirm({ title: t('Leave “{0}”?', b.name), text: t("You'll stop seeing this book. Someone will need to invite you again to come back."), label: t('Leave'), action: () => { app.leaveBook(); nav('/') } })}>
            <LogOut size={20} /><b>{t('Leave book')}</b>
          </button>
        )}
      </div>

      {roleSheet()}
      {confirm && <Confirm title={confirm.title} text={confirm.text} confirm={confirm.label} danger onConfirm={confirm.action} onClose={() => setConfirm(null)} />}
      {editing && (
        <BookEditor title={t('Edit book')} confirmLabel={t('Save')} initial={b} onClose={() => setEditing(false)}
          onConfirm={(name, emoji, currency) => app.updateBook({ name, emoji, currency })} />
      )}
    </div>
  )
}
