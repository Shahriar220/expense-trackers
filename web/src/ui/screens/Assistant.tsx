import { ArrowLeft, Lock, SendHorizontal, Sparkles, Trash2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { ASSISTANT_NAME } from '../../core/assistantBriefing'
import { friendlyLabel } from '../../core/dates'
import { formatMoney } from '../../core/format'
import { canAddAnything, category, memberName, type Book } from '../../core/models'
import type { DraftEntry } from '../../core/quickEntry'
import { MODEL_LABEL, MODEL_SIZE_LABEL } from '../../data/llm'
import { useApp, useBook } from '../../state/app'
import * as assistant from '../../state/assistant'
import { CategoryIcon, Confirm } from '../components/ui'
import { VoiceButton } from '../components/VoiceButton'

export default function Assistant() {
  const { uid, rangeTxs } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const { chat, busy, model } = assistant.useAssistant()
  const [input, setInput] = useState('')
  /** The words heard so far while the microphone is on; null when it's off. */
  const [hearing, setHearing] = useState<string | null>(null)
  const [confirmRemove, setConfirmRemove] = useState(false)
  const end = useRef<HTMLDivElement>(null)

  useEffect(() => {
    void assistant.open()
    return assistant.close
  }, [])
  useEffect(() => assistant.startChatFor(`${uid}/${b.id}`), [uid, b.id])
  useEffect(() => { if (chat.length) end.current?.scrollIntoView({ block: 'end' }) }, [chat.length, busy])

  const send = (text: string) => {
    if (!text.trim() || busy) return
    void assistant.sendMessage(text, b, uid, rangeTxs)
    setInput('')
  }
  const status = model.kind === 'ready' ? `${MODEL_LABEL} · in this browser` : model.kind === 'loading' ? 'Starting the model…' : 'Basic mode · in this browser'

  return (
    <div className="page narrow assistant">
      <header className="topbar">
        <button className="icon-btn" onClick={() => (history.length > 1 ? nav(-1) : nav('/'))} aria-label="Back"><ArrowLeft size={22} /></button>
        <div className="grow"><h1>{ASSISTANT_NAME}</h1><span className="hint">{status}</span></div>
        {chat.length > 0 && <button className="btn text" onClick={assistant.clearChat} disabled={busy}>Clear chat</button>}
      </header>

      <ModelCard model={model} />

      <div className="chat" role="log" aria-label="Chat">
        {chat.length === 0 && <Welcome b={b} canAdd={canAddAnything(b, uid)} onPick={send} />}
        {chat.map((m) => (
          <div key={m.id} className={`msg${m.fromUser ? ' mine' : ''}`}>
            <p>{m.text}</p>
            {m.draft && <DraftCard d={m.draft} b={b} uid={uid} onReview={(draft) => nav('/add', { state: { draft } })} />}
          </div>
        ))}
        {busy && <span className="hint">{model.kind === 'ready' ? 'Thinking…' : 'Working it out…'}</span>}
        <div ref={end} className="chat-end" />
      </div>

      <form className="composer" onSubmit={(e) => { e.preventDefault(); send(input) }}>
        <input className="input" value={hearing ?? input} readOnly={hearing !== null} onChange={(e) => setInput(e.target.value)} maxLength={500}
          placeholder={hearing === null ? 'Ask, or type “lunch 350”' : 'Listening…'} aria-label={`Message ${ASSISTANT_NAME}`} autoComplete="off" />
        {!input.trim() && <VoiceButton onText={send} onInterim={setHearing} disabled={busy} />}
        {hearing === null && <button className="icon-btn send" type="submit" disabled={busy || !input.trim()} aria-label="Send"><SendHorizontal size={20} /></button>}
      </form>

      {(model.kind === 'ready' || model.kind === 'idle' || model.kind === 'failed') && (
        <button className="btn text danger" style={{ alignSelf: 'center' }} onClick={() => setConfirmRemove(true)} disabled={busy}><Trash2 size={16} />Remove the model from this browser</button>
      )}
      {confirmRemove && <Confirm title="Remove the model?" text={`Frees ${MODEL_SIZE_LABEL}. Basic answers keep working, and you can download it again.`} confirm="Remove" danger
        onConfirm={() => void assistant.removeModel()} onClose={() => setConfirmRemove(false)} />}
    </div>
  )
}

function Welcome({ b, canAdd, onPick }: { b: Book; canAdd: boolean; onPick: (s: string) => void }) {
  const ideas = [
    'How much did I spend this month?', 'Am I over budget?', 'Show my biggest expenses',
    ...(canAdd ? ['lunch 350 bkash'] : []), ...(b.splitMode ? ['Who owes whom?'] : []), 'How do I invite someone?',
  ]
  return (
    <div className="empty">
      <Sparkles size={38} color="var(--primary)" aria-hidden />
      <h3>Hi, I'm {ASSISTANT_NAME}</h3>
      <p>Ask me about {b.name}: spending, budgets and balances. Tell me new entries in plain words, or ask how to use the app.</p>
      <div className="chips" style={{ justifyContent: 'center' }}>
        {ideas.map((s) => <button key={s} className="chip" onClick={() => onPick(s)}>{s}</button>)}
      </div>
      <span className="hint hstack" style={{ gap: 6 }}><Lock size={14} />Answers are worked out in this browser, not by an AI service.</span>
    </div>
  )
}

function DraftCard({ d, b, uid, onReview }: { d: DraftEntry; b: Book; uid: string | null; onReview: (d: DraftEntry) => void }) {
  const c = category(b, d.categoryId)
  const by = d.paidBy ? `paid by ${d.paidBy === uid ? 'you' : memberName(b, d.paidBy)}` : ''
  return (
    <div className="card stack" style={{ padding: 14, gap: 12 }}>
      <div className="hstack">
        <CategoryIcon c={c} size={40} />
        <div className="grow"><b style={{ display: 'block' }}>{d.title}</b><span className="hint">{[c.name, d.paymentMethod, friendlyLabel(d.date), by].filter(Boolean).join(' · ')}</span></div>
        <b>{d.type === 'income' ? '+' : ''}{formatMoney(d.amount, b.currency)}</b>
      </div>
      <button className="btn" onClick={() => onReview(d)}>Review and save</button>
    </div>
  )
}

/** Offers the model, shows its download, or says why it isn't available. */
function ModelCard({ model }: { model: assistant.ModelState }) {
  switch (model.kind) {
    case 'checking': case 'idle': case 'ready': return null
    case 'loading': return <div className="banner" role="status">Starting the model. This can take a little while.</div>
    case 'unsupported': return <div className="banner">Quick entries and common questions work here. {model.reason}</div>
    case 'downloading': return (
      <div className="card stack" style={{ gap: 10 }}>
        <div className="hstack spread">
          <span>Downloading {MODEL_LABEL}: {Math.floor(model.ratio * 100)}% of {MODEL_SIZE_LABEL}</span>
          <button className="btn text" onClick={assistant.cancelDownload}>Cancel</button>
        </div>
        {/* Not <Progress>, whose colours near 100% mean "over budget". */}
        <div className="progress" role="progressbar" aria-label="Download" aria-valuenow={Math.floor(model.ratio * 100)} aria-valuemin={0} aria-valuemax={100}><i style={{ width: `${model.ratio * 100}%` }} /></div>
        <span className="hint">Basic answers work in the meantime. Keep this tab open.</span>
      </div>
    )
    case 'failed': return (
      <div className="banner warn"><span className="grow">{model.reason}</span><button className="btn sm" onClick={() => void assistant.downloadModel()}>Try again</button></div>
    )
    case 'none': return (
      <div className="card stack" style={{ gap: 10 }}>
        <b>Basic mode</b>
        <p className="muted">Quick entries and common questions work now. For freer wording, download Google's {MODEL_LABEL} model once. It's free, needs no account, and runs on this computer.</p>
        <button className="btn tonal" style={{ alignSelf: 'flex-start' }} onClick={() => void assistant.downloadModel()}>Get the model ({MODEL_SIZE_LABEL})</button>
        <span className="hint">Use Wi-Fi. It works best with 8 GB of memory or more.</span>
      </div>
    )
  }
}
