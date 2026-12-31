import { useState } from 'react'
import { friendlyAuthError, sendPasswordReset, signInWithEmail, signInWithGoogle, signUpWithEmail } from '../../data/auth'
import { useEmulator } from '../../data/firebase'
import { LanguagePicker } from '../components/LanguagePicker'
import { AndroidDownload } from '../components/AndroidDownload'
import { AppLogo } from '../components/ui'
import { t } from '../../core/i18n'

export function Login() {
  const [mode, setMode] = useState<'in' | 'up'>('in')
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [info, setInfo] = useState<string | null>(null)

  const go = async (fn: () => Promise<unknown>) => {
    setBusy(true); setError(null); setInfo(null)
    try { await fn() } catch (e) { setError(friendlyAuthError(e)) } finally { setBusy(false) }
  }

  return (
    <div className="auth">
      <section className="auth-art">
        <div className="hstack"><AppLogo size={46} /><b style={{ fontSize: 18 }}>{t('Expense Tracker')}</b></div>
        <div className="stack" style={{ gap: 18 }}>
          <h1>{t('Share expenses with family, live.')}</h1>
          <ul style={{ paddingInlineStart: 18, margin: 0 }}>
            <li>{t('Shared books that sync instantly with the Android app')}</li>
            <li>{t('Split trips and group costs, then settle up in a tap')}</li>
            <li>{t('Budgets, insights, recurring bills and roles for every member')}</li>
          </ul>
        </div>
        <span style={{ opacity: 0.7, fontSize: 13 }}>{t('Your data is stored securely in Firebase.')}</span>
      </section>
      <section className="auth-form">
        <div className="stack auth-col">
        <div className="card stack" style={{ gap: 16 }}>
          <div>
            <h2 style={{ fontSize: 24, fontWeight: 800 }}>{mode === 'in' ? t('Welcome back') : t('Create your account')}</h2>
            <p className="muted">{mode === 'in' ? t('Sign in to see your books.') : t('Use the same account as on your phone to see the same books.')}</p>
            {useEmulator && <p className="badge" style={{ marginTop: 8 }}>{t('Local test mode (emulator)')}</p>}
          </div>
          <button className="btn outline block" disabled={busy} onClick={() => go(signInWithGoogle)}>
            <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden><path fill="#FFC107" d="M43.6 20.5H42V20H24v8h11.3C33.7 32.7 29.2 36 24 36c-6.6 0-12-5.4-12-12s5.4-12 12-12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 12.9 4 4 12.9 4 24s8.9 20 20 20 20-8.9 20-20c0-1.3-.1-2.4-.4-3.5z" /><path fill="#FF3D00" d="m6.3 14.7 6.6 4.8C14.7 15.1 19 12 24 12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 16.3 4 9.7 8.3 6.3 14.7z" /><path fill="#4CAF50" d="M24 44c5.2 0 9.9-2 13.4-5.2l-6.2-5.2C29.2 35.1 26.7 36 24 36c-5.2 0-9.6-3.3-11.3-7.9l-6.5 5C9.5 39.6 16.2 44 24 44z" /><path fill="#1976D2" d="M43.6 20.5H42V20H24v8h11.3c-.8 2.2-2.2 4.2-4.1 5.6l6.2 5.2C37 39.2 44 34 44 24c0-1.3-.1-2.4-.4-3.5z" /></svg>
            {t('Continue with Google')}
          </button>
          <div className="or">{t('or with email')}</div>
          <form className="stack" onSubmit={(e) => {
            e.preventDefault()
            go(() => (mode === 'in' ? signInWithEmail(email, password) : signUpWithEmail(name || email.split('@')[0], email, password)))
          }}>
            {mode === 'up' && (
              <label className="field"><span>{t('Your name')}</span>
                <input className="input" value={name} onChange={(e) => setName(e.target.value)} autoComplete="name" required />
              </label>
            )}
            <label className="field"><span>{t('Email')}</span>
              <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" required />
            </label>
            <label className="field"><span>{t('Password')}</span>
              <input className="input" type="password" value={password} onChange={(e) => setPassword(e.target.value)}
                autoComplete={mode === 'in' ? 'current-password' : 'new-password'} minLength={6} required />
            </label>
            {error && <p className="error-text" role="alert">{error}</p>}
            {info && <p className="hint" role="status">{info}</p>}
            <button className="btn block" type="submit" disabled={busy}>{busy ? t('Please wait…') : mode === 'in' ? t('Sign in') : t('Create account')}</button>
          </form>
          <div className="hstack spread wrap">
            <button className="btn text" onClick={() => { setMode(mode === 'in' ? 'up' : 'in'); setError(null) }}>
              {mode === 'in' ? t('Create an account') : t('I already have an account')}
            </button>
            {mode === 'in' && (
              <button className="btn text" onClick={() => email
                ? go(async () => { await sendPasswordReset(email); setInfo(t('Password reset email sent. Check your inbox.')) })
                : setError(t('Type your email first, then tap “Forgot password”.'))}>{t('Forgot password?')}</button>
            )}
          </div>
        </div>
        <AndroidDownload />
        <LanguagePicker />
        </div>
      </section>
    </div>
  )
}
