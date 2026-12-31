import { ArrowLeft, Lock, Minus, Plus, Repeat, Trash2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'
import { round2, shareOf } from '../../core/analytics'
import { fullLabel, todayIso } from '../../core/dates'
import { categoryName } from '../../core/categories'
import { amountInput, evaluate, formatMoney, parseAmount } from '../../core/format'
import {
  FREQUENCIES, PAYMENT_METHODS, SPLIT_TYPES, bookAccess, can, canAdd, canDelete, canEdit, categories, category,
  memberName, nextDate, people as bookPeople, settledTo,
  type Book, type Frequency, type Person, type SplitType, type Transaction, type TxType,
} from '../../core/models'
import { parseEntry, type DraftEntry } from '../../core/quickEntry'
import { ROLES } from '../../core/roles'
import { speechSupported } from '../../data/speech'
import { useApp, useBook } from '../../state/app'
import { Avatar, CategoryIcon, Confirm, Empty, Switch } from '../components/ui'
import { VoiceButton } from '../components/VoiceButton'
import { rich } from '../components/rich'
import { asciiDigits, localDigits, t } from '../../core/i18n'

export default function AddEdit() {
  const { id } = useParams()
  const { rangeTxs, allTxs } = useApp()
  const b = useBook()
  // An entry prepared elsewhere: nav('/add', { state: { draft } }). It only fills the form.
  const draft = (useLocation().state as { draft?: DraftEntry } | null)?.draft ?? null
  const existing = id ? rangeTxs?.find((t) => t.id === id) ?? allTxs?.find((t) => t.id === id) ?? null : null
  if (id && !existing) {
    return rangeTxs === null || (b.splitMode && allTxs === null)
      ? null
      : <div className="page narrow"><Empty emoji="🤷" title={t('Transaction not found')} text={t("It may have been deleted, or it's outside the months loaded. Go back and pick the month it's in.")} /></div>
  }
  if (existing?.type === 'settlement') return <SettlementDetail b={b} tx={existing} />
  // Keyed by book too: if the book changes (another tab, a notification link) the form starts fresh.
  return <Editor key={`${b.id}/${existing?.id ?? 'new'}`} b={b} existing={existing} draft={existing ? null : draft} />
}

const trimNum = (v: number) => (Number.isInteger(v) ? String(v) : v.toFixed(2))

function Editor({ b, existing, draft }: { b: Book; existing: Transaction | null; draft: DraftEntry | null }) {
  const { uid, saveTransaction, deleteTransaction, saveRule, send } = useApp()
  const nav = useNavigate()
  const me = uid ?? ''
  const people = bookPeople(b)
  const canExpense = canAdd(b, me, 'expense')
  const canIncome = canAdd(b, me, 'income')
  const readOnly = !!existing && !canEdit(b, me, existing)
  const mayDelete = !!existing && canDelete(b, me, existing)
  const canRecurring = can(b, me, 'manageBook')

  const [type, setType] = useState<TxType>(existing?.type ?? draft?.type ?? (!canExpense && canIncome ? 'income' : 'expense'))
  const [amountText, setAmountText] = useState(existing ? trimNum(existing.amount) : draft ? trimNum(draft.amount) : '')
  const [title, setTitle] = useState(existing?.title ?? draft?.title ?? '')
  const [categoryId, setCategoryId] = useState<string | null>(existing?.categoryId ?? draft?.categoryId ?? null)
  const [note, setNote] = useState(existing?.note ?? '')
  const [payment, setPayment] = useState(existing?.paymentMethod ?? draft?.paymentMethod ?? PAYMENT_METHODS[0])
  const [date, setDate] = useState(existing?.date ?? draft?.date ?? todayIso())
  const [paidBy, setPaidBy] = useState(existing?.paidBy ?? draft?.paidBy ?? me)
  const [recurring, setRecurring] = useState(false)
  const [frequency, setFrequency] = useState<Frequency>('monthly')
  const [split, setSplit] = useState(() => initialSplit(people, existing))
  const [error, setError] = useState<string | null>(null)
  const [confirmDelete, setConfirmDelete] = useState(false)
  /** The words heard so far while the microphone is on; null when it's off. */
  const [hearing, setHearing] = useState<string | null>(null)

  const amount = evaluate(amountText)
  const cats = categories(b).filter((c) => c.forIncome === (type === 'income') || c.id === 'other')
  const splitting = b.splitMode && type === 'expense'
  const kinds = (['expense', 'income'] as TxType[]).filter((t) => t === existing?.type || (t === 'income' ? canIncome : canExpense))
  const back = () => (history.length > 1 ? nav(-1) : nav('/'))

  const save = () => {
    if (readOnly) return
    if (!amount) { setError(t('Enter an amount')); return }
    const cat = categoryId && cats.some((c) => c.id === categoryId) ? categoryId : cats[0].id
    const [splits, splitError] = splitting ? splitResult(split, amount, people) : [{}, null]
    if (splitError) { setError(splitError); return }
    const ok = saveTransaction(b.id, existing, {
      type, amount, title, categoryId: cat, note, paymentMethod: payment, date, paidBy: paidBy || me,
      splitType: splitting ? split.type : 'equal', splits,
    })
    if (!ok) return
    if (recurring && !existing) {
      saveRule({
        id: '', title: title.trim() || categoryName(category(b, cat)), amount, type, categoryId: cat, paymentMethod: payment,
        frequency, nextDate: nextDate(frequency, date), active: true, createdBy: paidBy || me,
      })
    }
    back()
  }

  /** Fills the form from a spoken sentence. Nothing is saved until the user taps Save. */
  const fillFrom = (text: string) => {
    const d = parseEntry(text, b, me, todayIso())
    if (!d) {
      setTitle(text)
      send(t("Didn't hear an amount. Type it, or say something like “lunch 350”."))
      return
    }
    if (kinds.includes(d.type)) { setType(d.type); setCategoryId(d.categoryId) }
    setAmountText(trimNum(d.amount))
    setTitle(d.title)
    setPayment(d.paymentMethod)
    setDate(d.date)
    setPaidBy(d.paidBy ?? me)
    setError(null)
  }

  const accent = type === 'income' ? 'var(--income)' : 'var(--expense)'

  return (
    <div className="page narrow">
      <header className="topbar">
        <button className="icon-btn" onClick={back} aria-label={t('Back')}><ArrowLeft size={22} /></button>
        <h1>{!existing ? t('New transaction') : readOnly ? t('Transaction') : t('Edit transaction')}</h1>
        {mayDelete && <button className="icon-btn" onClick={() => setConfirmDelete(true)} aria-label={t('Delete')}><Trash2 size={20} /></button>}
      </header>

      <form className="card stack" style={{ gap: 18 }} onSubmit={(e) => { e.preventDefault(); save() }}>
        {!existing && speechSupported && (
          <div className="banner voice">
            <VoiceButton onText={fillFrom} onInterim={setHearing} />
            <span aria-live="polite">{hearing === null ? t('Say it: “lunch 350 taka yesterday”') : hearing || t('Listening…')}</span>
          </div>
        )}
        <fieldset disabled={readOnly} style={{ border: 0, padding: 0, margin: 0, display: 'contents' }}>
          {kinds.length > 1 && (
            <div className={`segmented ${type}`} role="tablist">
              {kinds.map((k) => (
                <button type="button" role="tab" key={k} aria-selected={type === k} className={type === k ? 'on' : ''}
                  onClick={() => { setType(k); setError(null) }}>{k === 'expense' ? t('Expense') : t('Income')}</button>
              ))}
            </div>
          )}
          <label className="field"><span>{t('Amount ({0})', b.currency)}</span>
            <input className="input amount" style={{ color: accent }} inputMode="decimal" autoFocus={!existing} placeholder="0"
              value={amountText} onChange={(e) => { setAmountText(asciiDigits(e.target.value).replace(/[^0-9.,+\-*/×÷]/g, '')); setError(null) }} aria-describedby="amount-hint" />
            <span id="amount-hint" className="hint">
              {amount && /[+\-*/×÷]/.test(amountText) ? `= ${formatMoney(amount, b.currency)}` : t('Tip: you can type sums like 120+35')}
            </span>
          </label>
          {error && <p className="error-text" role="alert">{error}</p>}

          <label className="field"><span>{t('Title')}</span>
            <input className="input" value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} placeholder={categoryName(category(b, categoryId ?? cats[0].id))} />
          </label>

          <div className="field"><span>{t('Category')}</span>
            <div className="cat-grid">
              {cats.map((c) => {
                const on = (categoryId ?? cats[0].id) === c.id
                return <button type="button" key={c.id} className={on ? 'on' : ''} onClick={() => setCategoryId(c.id)} aria-pressed={on}><CategoryIcon c={c} size={36} />{categoryName(c)}</button>
              })}
            </div>
          </div>

          {splitting && (
            <>
              <div className="field"><span>{t('Paid by')}</span><PeoplePicker people={people} selected={paidBy} me={me} b={b} onSelect={setPaidBy} /></div>
              <SplitEditor b={b} people={people} amount={amount ?? 0} state={split} onChange={(s) => { setSplit(s); setError(null) }} />
            </>
          )}

          <div className="grid-2" style={{ gap: 14 }}>
            <label className="field"><span>{t('Date')}</span>
              <input className="input" type="date" value={date} max="2100-12-31" onChange={(e) => e.target.value && setDate(e.target.value)} />
            </label>
            <label className="field"><span>{t('Paid with')}</span>
              <select className="input" value={payment} onChange={(e) => setPayment(e.target.value)}>
                {[...new Set([...PAYMENT_METHODS, payment])].map((m) => <option key={m} value={m}>{t(m)}</option>)}
              </select>
            </label>
          </div>

          <label className="field"><span>{t('Note')}</span>
            <textarea className="input" value={note} onChange={(e) => setNote(e.target.value)} maxLength={2000} rows={2} placeholder={t('Optional')} />
          </label>

          {!existing && canRecurring && (
            <div className="stack" style={{ gap: 10 }}>
              <label className="hstack spread">
                <span className="hstack"><Repeat size={18} color="var(--primary)" /><b>{t('Repeat automatically')}</b></span>
                <Switch checked={recurring} onChange={setRecurring} label={t('Repeat automatically')} />
              </label>
              {recurring && (
                <>
                  <div className="chips">{FREQUENCIES.map((f) => <button type="button" key={f.key} className={`chip${frequency === f.key ? ' on' : ''}`} onClick={() => setFrequency(f.key)}>{t(f.label)}</button>)}</div>
                  <span className="hint">{t('Next one is added on {0}.', fullLabel(nextDate(frequency, date)))}</span>
                </>
              )}
            </div>
          )}
        </fieldset>

        {existing && existing.createdByName && (
          <p className="hint">{t('Added by {0}', existing.createdByName)}{b.splitMode ? '' : existing.paidBy && existing.paidBy !== existing.createdBy ? ` · ${t('paid by {0}', memberName(b, existing.paidBy))}` : ''}</p>
        )}
        {readOnly ? (
          <div className="banner"><Lock size={18} style={{ flex: 'none' }} />{t("View only. Your role ({0}) can't change entries other people added.", t(ROLES[bookAccess(b, me).role].label))}</div>
        ) : (
          <button className="btn block" type="submit">{existing ? t('Update') : t('Save')}</button>
        )}
      </form>

      {confirmDelete && existing && (
        <Confirm title={t('Delete this transaction?')} text={t('Everyone in the book will stop seeing it. You can undo right after.')} confirm={t('Delete')} danger
          onConfirm={() => { deleteTransaction(existing); back() }} onClose={() => setConfirmDelete(false)} />
      )}
    </div>
  )
}

// ---------------------------------------------------------------- splitting

interface SplitState {
  type: SplitType
  included: Record<string, boolean>
  exact: Record<string, string>
  shares: Record<string, number>
}

function initialSplit(people: Person[], existing: Transaction | null): SplitState {
  const saved = existing?.splits ?? {}
  const empty = Object.keys(saved).length === 0
  const s: SplitState = { type: existing?.splitType ?? 'equal', included: {}, exact: {}, shares: {} }
  people.forEach((p) => {
    const v = saved[p.id]
    s.included[p.id] = empty || (v !== undefined && v > 0)
    s.exact[p.id] = existing?.splitType === 'exact' && v !== undefined ? trimNum(v) : ''
    s.shares[p.id] = existing?.splitType === 'shares' && v !== undefined ? Math.max(0, Math.floor(v)) : 1
  })
  return s
}

/** The splits map to store, or an error. Same rules as SplitState.result on Android. */
function splitResult(s: SplitState, amount: number, people: Person[]): [Record<string, number>, string | null] {
  if (s.type === 'equal') {
    const ids = people.filter((p) => s.included[p.id]).map((p) => p.id)
    if (!ids.length) return [{}, t('Pick at least one person to split with')]
    // Everyone included: store empty so people added later aren't left out.
    if (ids.length === people.length) return [{}, null]
    return [Object.fromEntries(ids.map((id) => [id, 1])), null]
  }
  if (s.type === 'exact') {
    const map = Object.fromEntries(people.flatMap((p) => { const v = parseAmount(s.exact[p.id] ?? ''); return v ? [[p.id, v]] : [] }))
    const diff = amount - Object.values(map).reduce((a, x) => a + x, 0)
    return [map, Math.abs(diff) > 0.009 ? t('Amounts must add up to the total') : null]
  }
  const map = Object.fromEntries(people.flatMap((p) => ((s.shares[p.id] ?? 0) > 0 ? [[p.id, s.shares[p.id]]] : [])))
  return [map, Object.keys(map).length ? null : t('Give at least one person a share')]
}

function PeoplePicker({ people, selected, me, b, onSelect }: { people: Person[]; selected: string; me: string; b: Book; onSelect: (id: string) => void }) {
  return (
    <div className="chips" role="radiogroup" aria-label={t('Paid by')}>
      {people.map((p) => (
        <button type="button" role="radio" aria-checked={p.id === selected} key={p.id} className={`chip${p.id === selected ? ' on' : ''}`} onClick={() => onSelect(p.id)} style={{ height: 40, paddingInlineStart: 4 }}>
          <Avatar name={p.name} id={p.id} photo={b.members[p.id]?.photoUrl} small />{p.id === me ? t('You') : p.name}
        </button>
      ))}
    </div>
  )
}

function SplitEditor({ b, people, amount, state, onChange }: { b: Book; people: Person[]; amount: number; state: SplitState; onChange: (s: SplitState) => void }) {
  const preview = useMemo(() => {
    const [splits, err] = splitResult(state, amount, people)
    if (err && state.type !== 'exact') return {}
    return shareOf({ type: 'expense', amount, splits, splitType: state.type } as Transaction, people.map((p) => p.id))
  }, [state, amount, people])
  const exactLeft = round2(amount - people.reduce((a, p) => a + (parseAmount(state.exact[p.id] ?? '') ?? 0), 0))
  const set = (patch: Partial<SplitState>) => onChange({ ...state, ...patch })

  return (
    <div className="field">
      <span>{t('Split')}</span>
      <div className="segmented" role="tablist">
        {SPLIT_TYPES.map((s) => <button type="button" role="tab" aria-selected={state.type === s.key} key={s.key} className={state.type === s.key ? 'on' : ''} onClick={() => set({ type: s.key })}>{t(s.label)}</button>)}
      </div>
      <div className="list">
        {people.map((p) => (
          <div key={p.id} className="row static" style={{ padding: '8px 4px' }}>
            <Avatar name={p.name} id={p.id} photo={b.members[p.id]?.photoUrl} small />
            <span className="grow title" style={{ fontWeight: 550 }}>{p.name}{p.isGuest && <span className="hint"> · {t('guest')}</span>}</span>
            {state.type === 'equal' && (
              <>
                <span className="hint">{state.included[p.id] && preview[p.id] !== undefined ? formatMoney(preview[p.id], b.currency) : ''}</span>
                <input type="checkbox" checked={!!state.included[p.id]} onChange={(e) => set({ included: { ...state.included, [p.id]: e.target.checked } })}
                  aria-label={t('Include {0}', p.name)} style={{ width: 20, height: 20, accentColor: 'var(--primary)' }} />
              </>
            )}
            {state.type === 'exact' && (
              <input className="input" style={{ width: 120, height: 40 }} inputMode="decimal" placeholder="0" value={state.exact[p.id] ?? ''}
                onChange={(e) => set({ exact: { ...state.exact, [p.id]: amountInput(e.target.value) } })} aria-label={t("{0}'s amount", p.name)} />
            )}
            {state.type === 'shares' && (
              <span className="hstack" style={{ gap: 4 }}>
                <span className="hint" style={{ minWidth: 70, textAlign: 'end' }}>{preview[p.id] ? formatMoney(preview[p.id], b.currency) : ''}</span>
                <button type="button" className="icon-btn" onClick={() => set({ shares: { ...state.shares, [p.id]: Math.max(0, (state.shares[p.id] ?? 0) - 1) } })} aria-label={t('Fewer shares for {0}', p.name)}><Minus size={16} /></button>
                <b style={{ minWidth: 18, textAlign: 'center' }}>{localDigits(state.shares[p.id] ?? 0)}</b>
                <button type="button" className="icon-btn" onClick={() => set({ shares: { ...state.shares, [p.id]: (state.shares[p.id] ?? 0) + 1 } })} aria-label={t('More shares for {0}', p.name)}><Plus size={16} /></button>
              </span>
            )}
          </div>
        ))}
      </div>
      {state.type === 'exact' && (
        <span className={Math.abs(exactLeft) > 0.009 ? 'error-text' : 'hint'}>
          {Math.abs(exactLeft) <= 0.009 ? t('Adds up ✓') : exactLeft > 0 ? t('{0} left to assign', formatMoney(exactLeft, b.currency)) : t('{0} too much', formatMoney(-exactLeft, b.currency))}
        </span>
      )}
    </div>
  )
}

// ---------------------------------------------------------------- settle-up payments

function SettlementDetail({ b, tx }: { b: Book; tx: Transaction }) {
  const { uid, deleteTransaction } = useApp()
  const nav = useNavigate()
  const [confirm, setConfirm] = useState(false)
  const back = () => (history.length > 1 ? nav(-1) : nav('/balances'))
  return (
    <div className="page narrow">
      <header className="topbar">
        <button className="icon-btn" onClick={back} aria-label={t('Back')}><ArrowLeft size={22} /></button>
        <h1>{t('Settle-up payment')}</h1>
        {canDelete(b, uid, tx) && <button className="icon-btn" onClick={() => setConfirm(true)} aria-label={t('Delete')}><Trash2 size={20} /></button>}
      </header>
      <div className="card stack" style={{ alignItems: 'center', textAlign: 'center', gap: 14 }}>
        <div className="hstack" style={{ gap: 18 }}>
          <Avatar name={memberName(b, tx.paidBy)} id={tx.paidBy} photo={b.members[tx.paidBy]?.photoUrl} />
          <span className="flip" style={{ fontSize: 22 }}>→</span>
          <Avatar name={memberName(b, settledTo(tx))} id={settledTo(tx) ?? '?'} photo={b.members[settledTo(tx) ?? '']?.photoUrl} />
        </div>
        <b style={{ fontSize: 28 }}>{formatMoney(tx.amount, b.currency)}</b>
        <p>{rich('{0} paid {1}', <b>{memberName(b, tx.paidBy)}</b>, <b>{memberName(b, settledTo(tx))}</b>)}</p>
        <div style={{ width: '100%' }}>
          <div className="kv"><span>{t('Date')}</span><b>{fullLabel(tx.date)}</b></div>
          <div className="kv"><span>{t('Method')}</span><b>{t(tx.paymentMethod)}</b></div>
          {tx.note && <div className="kv"><span>{t('Note')}</span><b>{tx.note}</b></div>}
          <div className="kv"><span>{t('Recorded by')}</span><b>{tx.createdByName}</b></div>
        </div>
        <p className="hint">{t("Settle-ups move balances, not spending: they don't count in totals or budgets.")}</p>
      </div>
      {confirm && <Confirm title={t('Delete this payment?')} text={t('Balances go back to how they were before it.')} confirm={t('Delete')} danger onConfirm={() => { deleteTransaction(tx); back() }} onClose={() => setConfirm(false)} />}
    </div>
  )
}
