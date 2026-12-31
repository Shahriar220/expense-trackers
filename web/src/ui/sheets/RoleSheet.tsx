import { ChevronDown, ChevronUp, Info } from 'lucide-react'
import { useState } from 'react'
import {
  ASSIGNABLE, BOOK_PERMS, EXPENSE_PERMS, INCOME_PERMS, PERMISSION_LABEL, ROLES, accessOf, customAccess,
  type Access, type Permission,
} from '../../core/roles'
import { ROLE_ICONS, Sheet, Switch } from '../components/ui'
import { t } from '../../core/i18n'

const CONFIRM = {
  invite: (role: string) => t('Invite as {0}', role), join: (role: string) => t('Join as {0}', role), save: (role: string) => t('Save as {0}', role),
}

/** Pick a preset role, or switch individual permissions on and off. */
export function RoleSheet({ title, subtitle, initial, confirmLabel, onConfirm, onClose }: {
  title: string; subtitle?: string; initial: Access; confirmLabel: 'invite' | 'join' | 'save'
  onConfirm: (a: Access) => void; onClose: () => void
}) {
  const [access, setAccess] = useState<Access>(initial.role === 'owner' ? accessOf('admin') : initial)
  const [custom, setCustom] = useState(initial.role === 'custom')

  const toggle = (p: Permission, on: boolean) => {
    const set = new Set(access.perms)
    if (on) set.add(p); else set.delete(p)
    setAccess(customAccess(set))
  }

  const group = (label: string, perms: Permission[]) => (
    <div className="stack" style={{ gap: 6 }}>
      <b style={{ fontSize: 13, color: 'var(--on-2)' }}>{label}</b>
      {perms.map((p) => (
        <label key={p} className="hstack spread" style={{ padding: '4px 2px' }}>
          <span>{t(PERMISSION_LABEL[p])}</span>
          <Switch checked={access.perms.includes(p)} onChange={(v) => toggle(p, v)} label={`${label}: ${t(PERMISSION_LABEL[p])}`} />
        </label>
      ))}
    </div>
  )

  return (
    <Sheet title={title} subtitle={subtitle} onClose={onClose}>
      <div className="stack" role="radiogroup" aria-label={t('Role')} style={{ gap: 8 }}>
        {ASSIGNABLE.map((r) => {
          const Icon = ROLE_ICONS[r]
          const on = access.role === r
          return (
            <button key={r} role="radio" aria-checked={on} className="row" onClick={() => setAccess(accessOf(r))}
              style={{ border: `1.5px solid ${on ? 'var(--primary)' : 'var(--outline)'}`, background: on ? 'color-mix(in srgb, var(--primary) 9%, transparent)' : undefined }}>
              <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}><Icon size={20} /></span>
              <span className="grow">
                <span className="title" style={{ display: 'block' }}>{t(ROLES[r].label)}</span>
                <span className="sub" style={{ display: 'block', whiteSpace: 'normal' }}>{t(ROLES[r].description)}</span>
              </span>
              <input type="radio" readOnly checked={on} tabIndex={-1} aria-hidden style={{ accentColor: 'var(--primary)', width: 18, height: 18 }} />
            </button>
          )
        })}
      </div>

      <button className="btn text" style={{ alignSelf: 'flex-start' }} onClick={() => setCustom(!custom)} aria-expanded={custom}>
        {custom ? <ChevronUp size={18} /> : <ChevronDown size={18} />} {t('Customize permissions')}
        {access.role === 'custom' && <span className="badge">{t('Custom')}</span>}
      </button>
      {custom && (
        <div className="card flat stack" style={{ background: 'var(--surface-2)' }}>
          {group(t('Expenses'), EXPENSE_PERMS)}
          {group(t('Income'), INCOME_PERMS)}
          {group(t('Book'), BOOK_PERMS)}
        </div>
      )}
      <div className="banner"><Info size={18} style={{ flex: 'none' }} />{t('Anyone who can add income or expenses can always edit and delete the entries they added themselves.')}</div>
      <button className="btn block" onClick={() => { onConfirm(access); onClose() }}>{CONFIRM[confirmLabel](t(ROLES[access.role].label))}</button>
    </Sheet>
  )
}
