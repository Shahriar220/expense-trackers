import { ChartPie, House, ListChecks, Plus, Receipt, Scale, Settings, Sparkles } from 'lucide-react'
import type { ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { ASSISTANT_NAME } from '../core/assistantBriefing'
import { canAddAnything } from '../core/models'
import { useApp } from '../state/app'
import { AppLogo } from './components/ui'
import { msg, t } from '../core/i18n'

const TABS = [
  { path: '/', label: msg('Home'), icon: House },
  { path: '/activity', label: msg('Activity'), icon: Receipt },
  { path: '/insights', label: msg('Insights'), icon: ChartPie },
  { path: '/more', label: msg('More'), icon: Settings },
]

export function Shell({ children }: { children: ReactNode }) {
  const { book, uid } = useApp()
  const nav = useNavigate()
  const { pathname } = useLocation()
  const canAdd = !!book && canAddAnything(book, uid)
  // The add/edit screen has its own Save button at the bottom, and the assistant its text box; keep the bar out of its way.
  const editing = pathname === '/add' || pathname === '/assistant' || pathname.startsWith('/tx/')
  const active = (p: string) => (p === '/' ? pathname === '/' : pathname.startsWith(p))
  // The wide-screen sidebar has room for more than the phone tab bar.
  const tasksTab = { path: '/tasks', label: msg('Tasks'), icon: ListChecks }
  const assistantTab = { path: '/assistant', label: ASSISTANT_NAME, icon: Sparkles }
  const side = [...TABS.slice(0, 3), assistantTab, tasksTab, ...(book?.splitMode ? [{ path: '/balances', label: msg('Balances'), icon: Scale }] : []), TABS[3]]

  return (
    <div className="shell">
      <nav className="sidebar" aria-label={t('Main')}>
        <div className="brand"><AppLogo size={34} />{t('Expense Tracker')}</div>
        <button className="btn gradient add-cta" onClick={() => nav('/add')} disabled={!canAdd}
          title={canAdd ? t('Add a transaction (N)') : book ? t("Your role can't add entries") : t('Create a book first')}>
          <Plus size={20} />{t('Add transaction')}
        </button>
        {side.map((tab) => (
          <button key={tab.path} className={`nav-item${active(tab.path) ? ' active' : ''}`} onClick={() => nav(tab.path)} aria-current={active(tab.path) ? 'page' : undefined}>
            <tab.icon size={20} />{t(tab.label)}
          </button>
        ))}
        <div className="sidebar-foot">{t('Syncs live with the Android app.')}</div>
      </nav>

      <main className="main">{children}</main>

      {!editing && <nav className="bottombar" aria-label={t('Main')}>
        {TABS.slice(0, 2).map((tab) => <Tab key={tab.path} {...tab} on={active(tab.path)} onClick={() => nav(tab.path)} />)}
        <div className="fab-slot">
          <button className="fab" onClick={() => nav('/add')} disabled={!canAdd} aria-label={t('Add transaction')}><Plus size={30} strokeWidth={2.6} /></button>
          {t('Add')}
        </div>
        {TABS.slice(2).map((tab) => <Tab key={tab.path} {...tab} on={active(tab.path)} onClick={() => nav(tab.path)} />)}
      </nav>}
    </div>
  )
}

function Tab({ label, icon: Icon, on, onClick }: { label: string; icon: typeof House; on: boolean; onClick: () => void }) {
  return (
    <button className={`tab${on ? ' active' : ''}`} onClick={onClick} aria-current={on ? 'page' : undefined}>
      <span className="pill"><Icon size={22} /></span>{t(label)}
    </button>
  )
}
