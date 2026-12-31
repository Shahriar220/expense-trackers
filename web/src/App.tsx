import { lazy, Suspense, useEffect, useState } from 'react'
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from 'react-router'
import { firebaseReady } from './data/firebase'
import { useLanguage } from './state/language'
import { AppProvider, useApp } from './state/app'
import { Loading, Toasts } from './ui/components/ui'
import { Shell } from './ui/Shell'
import { Theme } from './ui/Theme'
import { Login } from './ui/screens/Login'
import { Home } from './ui/screens/Home'
import { BookEditor, ConfirmEmailCard, InviteCard, JoinBookSheet } from './ui/sheets/BookSheets'
import { AppLogo, Empty } from './ui/components/ui'
import { rich } from './ui/components/rich'
import { t } from './core/i18n'

// Less-used screens load on demand to keep the first load small.
const Activity = lazy(() => import('./ui/screens/Activity'))
const Insights = lazy(() => import('./ui/screens/Insights'))
const AddEdit = lazy(() => import('./ui/screens/AddEdit'))
const Balances = lazy(() => import('./ui/screens/Balances'))
const Share = lazy(() => import('./ui/screens/Share'))
const Budgets = lazy(() => import('./ui/screens/Budgets'))
const Categories = lazy(() => import('./ui/screens/Categories'))
const Recurring = lazy(() => import('./ui/screens/Recurring'))
const More = lazy(() => import('./ui/screens/More'))
const Tasks = lazy(() => import('./ui/screens/Tasks'))
const Assistant = lazy(() => import('./ui/screens/Assistant'))

export default function App() {
  const lang = useLanguage()
  if (!firebaseReady) return <><Theme /><SetupNeeded /></>
  return (
    <AppProvider>
      <Theme />
      <BrowserRouter>
        {/* A new language redraws every screen; the data stays loaded. */}
        <Gate key={lang} />
      </BrowserRouter>
      <Toasts />
    </AppProvider>
  )
}

function Gate() {
  const { user, books, booksError } = useApp()
  if (user === undefined) return <Loading />
  if (user === null) return <Login />
  if (booksError) return <Empty emoji="⚠️" title={t("Couldn't load your books")} text={booksError} />
  if (books === null) return <Loading label={t('Loading your books…')} />
  if (books.length === 0) return <Welcome />
  return (
    <Shell>
      <Shortcuts />
      <Suspense fallback={null}>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/activity" element={<Activity />} />
          <Route path="/insights" element={<Insights />} />
          <Route path="/add" element={<AddEdit />} />
          <Route path="/tx/:id" element={<AddEdit />} />
          <Route path="/balances" element={<Balances />} />
          <Route path="/share" element={<Share />} />
          <Route path="/budgets" element={<Budgets />} />
          <Route path="/categories" element={<Categories />} />
          <Route path="/recurring" element={<Recurring />} />
          <Route path="/more" element={<More />} />
          <Route path="/tasks" element={<Tasks />} />
          <Route path="/assistant" element={<Assistant />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </Suspense>
    </Shell>
  )
}

/** "N" opens a new transaction, like a compose shortcut. */
function Shortcuts() {
  const nav = useNavigate()
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const at = e.target as HTMLElement
      if (e.metaKey || e.ctrlKey || e.altKey || at.closest('input, textarea, select, [contenteditable], [role=dialog]')) return
      if (e.key === 'n' || e.key === 'N') { e.preventDefault(); nav('/add') }
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [nav])
  return null
}

function Welcome() {
  const { createBook, invites, acceptInvite, declineInvite, signOut } = useApp()
  const [sheet, setSheet] = useState<'create' | 'join' | null>(null)
  return (
    <div className="center" style={{ padding: 20 }}>
      <div className="card stack" style={{ width: 'min(460px, 100%)', alignItems: 'center', textAlign: 'center', gap: 14 }}>
        <AppLogo size={64} />
        <h2 style={{ fontSize: 22, fontWeight: 800 }}>{t('Start your first book')}</h2>
        <p className="muted">{t('A book holds shared expenses: one for the household, another for a trip. Invite your family and everyone sees the same numbers.')}</p>
        {invites.map((b) => <InviteCard key={b.id} b={b} onAccept={() => acceptInvite(b)} onDecline={() => declineInvite(b)} />)}
        <ConfirmEmailCard />
        <button className="btn block" onClick={() => setSheet('create')}>{t('Create a book')}</button>
        <button className="btn outline block" onClick={() => setSheet('join')}>{t('Join with invite code')}</button>
        <button className="btn text" onClick={signOut}>{t('Sign out')}</button>
      </div>
      {sheet === 'create' && <BookEditor title={t('New book')} confirmLabel={t('Create book')} showType showInvites onConfirm={createBook} onClose={() => setSheet(null)} />}
      {sheet === 'join' && <JoinBookSheet onClose={() => setSheet(null)} />}
    </div>
  )
}

function SetupNeeded() {
  return (
    <div className="center" style={{ padding: 20 }}>
      <div className="card stack" style={{ width: 'min(520px, 100%)', gap: 12 }}>
        <AppLogo size={56} />
        <h2 style={{ fontSize: 20, fontWeight: 800 }}>{t("Firebase isn't configured")}</h2>
        <p className="muted">{rich('Copy {0} to {1} and fill in the web app config from Firebase console → Project settings → Your apps. Or run {2} to try it locally.',
          <code>web/.env.example</code>, <code>web/.env.local</code>, <code>npm run dev:emulator</code>)}</p>
      </div>
    </div>
  )
}
