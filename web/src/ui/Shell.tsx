import { ChartPie, House, ListChecks, Plus, Receipt, Scale, Settings, Sparkles } from 'lucide-react'
import type { ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { ASSISTANT_NAME } from '../core/assistantBriefing'
import { canAddAnything } from '../core/models'
import { useApp } from '../state/app'
import { AppLogo } from './components/ui'

const TABS = [
  { path: '/', label: 'Home', icon: House },
  { path: '/activity', label: 'Activity', icon: Receipt },
  { path: '/insights', label: 'Insights', icon: ChartPie },
  { path: '/more', label: 'More', icon: Settings },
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
  const tasksTab = { path: '/tasks', label: 'Tasks', icon: ListChecks }
  const assistantTab = { path: '/assistant', label: ASSISTANT_NAME, icon: Sparkles }
  const side = [...TABS.slice(0, 3), assistantTab, tasksTab, ...(book?.splitMode ? [{ path: '/balances', label: 'Balances', icon: Scale }] : []), TABS[3]]

  return (
    <div className="shell">
      <nav className="sidebar" aria-label="Main">
        <div className="brand"><AppLogo size={34} />Expense Tracker</div>
        <button className="btn gradient add-cta" onClick={() => nav('/add')} disabled={!canAdd}
          title={canAdd ? 'Add a transaction (N)' : book ? "Your role can't add entries" : 'Create a book first'}>
          <Plus size={20} />Add transaction
        </button>
        {side.map((t) => (
          <button key={t.path} className={`nav-item${active(t.path) ? ' active' : ''}`} onClick={() => nav(t.path)} aria-current={active(t.path) ? 'page' : undefined}>
            <t.icon size={20} />{t.label}
          </button>
        ))}
        <div className="sidebar-foot">Syncs live with the Android app.</div>
      </nav>

      <main className="main">{children}</main>

      {!editing && <nav className="bottombar" aria-label="Main">
        {TABS.slice(0, 2).map((t) => <Tab key={t.path} {...t} on={active(t.path)} onClick={() => nav(t.path)} />)}
        <div className="fab-slot">
          <button className="fab" onClick={() => nav('/add')} disabled={!canAdd} aria-label="Add transaction"><Plus size={30} strokeWidth={2.6} /></button>
          Add
        </div>
        {TABS.slice(2).map((t) => <Tab key={t.path} {...t} on={active(t.path)} onClick={() => nav(t.path)} />)}
      </nav>}
    </div>
  )
}

function Tab({ label, icon: Icon, on, onClick }: { label: string; icon: typeof House; on: boolean; onClick: () => void }) {
  return (
    <button className={`tab${on ? ' active' : ''}`} onClick={onClick} aria-current={on ? 'page' : undefined}>
      <span className="pill"><Icon size={22} /></span>{label}
    </button>
  )
}
