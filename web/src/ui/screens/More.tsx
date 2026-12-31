import {
  Bell, ChevronRight, Download, LayoutGrid, ListChecks, LogOut, Monitor, Moon, Pencil, Repeat, Scale, Sparkles, Sun, Target, Users,
} from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useNavigate } from 'react-router'
import { ASSISTANT_NAME } from '../../core/assistantBriefing'
import { can } from '../../core/models'
import { askPermission, disablePush, enablePush, notificationsSupported, pushConfigured } from '../../data/push'
import { useApp, useBook } from '../../state/app'
import { PALETTES, updateSettings, useSettings, type PaletteName, type ThemeMode } from '../../state/settings'
import { LanguagePicker } from '../components/LanguagePicker'
import { AndroidDownload } from '../components/AndroidDownload'
import { Avatar, Confirm, SectionTitle, Sheet, Switch } from '../components/ui'
import { t, tn } from '../../core/i18n'

export default function More() {
  const app = useApp()
  const b = useBook()
  const s = useSettings()
  const nav = useNavigate()
  const [editName, setEditName] = useState(false)
  const [confirmOut, setConfirmOut] = useState(false)
  const [splitConfirm, setSplitConfirm] = useState(false)
  const [perm, setPerm] = useState(notificationsSupported() ? Notification.permission : 'denied')
  const u = app.user!
  const name = u.displayName || u.email?.split('@')[0] || t('Me')

  const toggleNotify = async (key: 'notifyNew' | 'notifyBudget' | 'notifyRecurring', on: boolean) => {
    if (on && !(await askPermission())) app.send(t('Notifications are blocked. Allow them for this site in your browser settings.'))
    setPerm(notificationsSupported() ? Notification.permission : 'denied')
    updateSettings({ [key]: on })
  }
  const togglePush = async (on: boolean) => {
    if (on) {
      const err = await enablePush().catch((e: Error) => e.message)
      if (err) { app.send(err); return }
      app.send(t('Instant push is on for this browser'))
    } else await disablePush()
    updateSettings({ serverPush: on })
    setPerm(notificationsSupported() ? Notification.permission : 'denied')
  }

  return (
    <div className="page narrow">
      <header className="topbar"><h1>{t('More')}</h1></header>

      <div className="card hstack">
        <Avatar name={name} id={u.uid} photo={u.photoURL} />
        <div className="grow"><b style={{ display: 'block' }}>{name}</b><span className="hint">{u.email}</span></div>
        <button className="icon-btn" onClick={() => setEditName(true)} aria-label={t('Change your name')}><Pencil size={18} /></button>
      </div>

      <SectionTitle>{b.emoji} {b.name}</SectionTitle>
      <div className="card tight">
        <NavRow icon={<Sparkles size={20} />} title={ASSISTANT_NAME} sub={t('Ask about spending, or add entries in plain words')} onClick={() => nav('/assistant')} />
        <NavRow icon={<ListChecks size={20} />} title={t('Tasks')} sub={t('Shared to-dos with due dates and owners')} onClick={() => nav('/tasks')} />
        <NavRow icon={<Users size={20} />} title={t('Share & members')} sub={tn('{0} member · roles and invites', '{0} members · roles and invites', b.memberIds.length)} onClick={() => nav('/share')} />
        {b.splitMode && <NavRow icon={<Scale size={20} />} title={t('Balances')} sub={t('Who owes whom, settle up')} onClick={() => nav('/balances')} />}
        <NavRow icon={<Target size={20} />} title={t('Budgets')} sub={t('Monthly and per-category limits')} onClick={() => nav('/budgets')} />
        <NavRow icon={<LayoutGrid size={20} />} title={t('Categories')} sub={t('Add your own')} onClick={() => nav('/categories')} />
        <NavRow icon={<Repeat size={20} />} title={t('Recurring')} sub={t('Rent, salary, subscriptions')} onClick={() => nav('/recurring')} />
        <NavRow icon={<Download size={20} />} title={t('Export everything (CSV)')} sub={t('Opens in Excel or Google Sheets')} onClick={() => app.exportCsv(true)} />
        {can(b, app.uid, 'manageBook') && (
          <div className="row static">
            <span className="cat-icon" style={{ background: 'var(--surface-2)' }}><Scale size={20} /></span>
            <div className="grow"><b style={{ display: 'block' }}>{t('Split expenses')}</b><span className="sub" style={{ display: 'block', whiteSpace: 'normal' }}>{t('Track who paid and who owes, like a group trip.')}</span></div>
            <Switch checked={b.splitMode} onChange={(v) => (v ? app.updateBook({ splitMode: true }, t('Split expenses turned on')) : setSplitConfirm(true))} label={t('Split expenses')} />
          </div>
        )}
      </div>

      <SectionTitle>{t('Notifications')}</SectionTitle>
      <div className="card stack">
        {perm === 'denied' && notificationsSupported() && <div className="banner warn"><Bell size={18} />{t("Notifications are blocked for this site. Allow them in the browser's site settings.")}</div>}
        <ToggleRow title={t('New entries by others')} sub={t('While this site is open in a tab')} checked={s.notifyNew} onChange={(v) => toggleNotify('notifyNew', v)} />
        <ToggleRow title={t('Budget alerts')} sub={t('At 80% and 100% of a limit')} checked={s.notifyBudget} onChange={(v) => toggleNotify('notifyBudget', v)} />
        <ToggleRow title={t('Recurring entries added')} checked={s.notifyRecurring} onChange={(v) => toggleNotify('notifyRecurring', v)} />
        <ToggleRow title={t('Instant push (Cloud Functions)')} sub={pushConfigured() ? t('Even when the site is closed') : t('Not set up for this site yet')} checked={s.serverPush} onChange={togglePush} disabled={!pushConfigured()} />
      </div>

      <SectionTitle>{t('Language')}</SectionTitle>
      <div className="card"><LanguagePicker /></div>

      <SectionTitle>{t('Appearance')}</SectionTitle>
      <div className="card stack" style={{ gap: 16 }}>
        <div className="segmented" role="radiogroup" aria-label={t('Theme')}>
          {([['system', t('System'), Monitor], ['light', t('Light'), Sun], ['dark', t('Dark'), Moon]] as [ThemeMode, string, typeof Sun][]).map(([k, l, I]) => (
            <button key={k} role="radio" aria-checked={s.theme === k} className={s.theme === k ? 'on' : ''} onClick={() => updateSettings({ theme: k })}>
              <span className="hstack" style={{ justifyContent: 'center', gap: 6 }}><I size={16} />{l}</span>
            </button>
          ))}
        </div>
        <div className="field"><span>{t('Color palette')}</span>
          <div className="hstack wrap" style={{ gap: 16 }}>
            {(Object.keys(PALETTES) as PaletteName[]).map((k) => (
              <button key={k} className={`palette-swatch${s.palette === k ? ' on' : ''}`} onClick={() => updateSettings({ palette: k })} aria-pressed={s.palette === k}>
                <i style={{ background: `linear-gradient(135deg, ${PALETTES[k].gradient.join(', ')})` }} />{t(PALETTES[k].label)}
              </button>
            ))}
          </div>
        </div>
      </div>

      <SectionTitle>{t('Android app')}</SectionTitle>
      <AndroidDownload />

      <div className="card tight">
        <button className="row" style={{ color: 'var(--expense)' }} onClick={() => setConfirmOut(true)}><LogOut size={20} /><b>{t('Sign out')}</b></button>
      </div>
      <p className="hint" style={{ textAlign: 'center' }}>{t('Fingerprint lock and daily reminders are on the Android app.')}</p>

      {editName && <NameSheet initial={name} onSave={app.updateName} onClose={() => setEditName(false)} />}
      {confirmOut && <Confirm title={t('Sign out?')} text={t('Your data stays safe in the cloud. Sign back in anytime.')} confirm={t('Sign out')} onConfirm={app.signOut} onClose={() => setConfirmOut(false)} />}
      {splitConfirm && <Confirm title={t('Turn off split expenses?')} text={t('Balances are hidden but nothing is deleted. Turn it back on anytime.')} confirm={t('Turn off')} onConfirm={() => app.updateBook({ splitMode: false }, t('Split expenses turned off'))} onClose={() => setSplitConfirm(false)} />}
    </div>
  )
}

function NavRow({ icon, title, sub, onClick }: { icon: ReactNode; title: string; sub: string; onClick: () => void }) {
  return (
    <button className="row" onClick={onClick}>
      <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 12%, transparent)', color: 'var(--primary)' }}>{icon}</span>
      <div className="grow"><b style={{ display: 'block' }}>{title}</b><span className="sub" style={{ display: 'block' }}>{sub}</span></div>
      <ChevronRight size={18} className="muted flip" />
    </button>
  )
}

function ToggleRow({ title, sub, checked, onChange, disabled }: { title: string; sub?: string; checked: boolean; onChange: (v: boolean) => void; disabled?: boolean }) {
  return (
    <label className="hstack spread" style={{ opacity: disabled ? 0.5 : 1 }}>
      <span><b style={{ display: 'block', fontWeight: 600 }}>{title}</b>{sub && <span className="hint">{sub}</span>}</span>
      {disabled ? <Switch checked={false} onChange={() => undefined} label={title} /> : <Switch checked={checked} onChange={onChange} label={title} />}
    </label>
  )
}

function NameSheet({ initial, onSave, onClose }: { initial: string; onSave: (n: string) => void; onClose: () => void }) {
  const [name, setName] = useState(initial)
  return (
    <Sheet title={t('Your name')} subtitle={t('Shown to people you share books with.')} onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); if (name.trim()) { onSave(name.trim()); onClose() } }}>
        <input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={40} aria-label={t('Your name')} />
        <button className="btn block" type="submit" disabled={!name.trim()}>{t('Save')}</button>
      </form>
    </Sheet>
  )
}
