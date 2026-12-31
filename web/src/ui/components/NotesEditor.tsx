import { Bold, Italic, List, ListOrdered, Strikethrough } from 'lucide-react'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { htmlToNotes, notesToHtml, parseNotes, type Span } from '../../core/notes'
import { msg, t } from '../../core/i18n'

type Command = 'bold' | 'italic' | 'strikeThrough' | 'insertUnorderedList' | 'insertOrderedList'

const TOOLS: { cmd: Command; label: string; keys: string; icon: typeof Bold }[] = [
  { cmd: 'bold', label: msg('Bold'), keys: '⌘B', icon: Bold },
  { cmd: 'italic', label: msg('Italic'), keys: '⌘I', icon: Italic },
  { cmd: 'strikeThrough', label: msg('Strikethrough'), keys: '⌘⇧X', icon: Strikethrough },
  { cmd: 'insertUnorderedList', label: msg('Bulleted list'), keys: '⌘⇧8', icon: List },
  { cmd: 'insertOrderedList', label: msg('Numbered list'), keys: '⌘⇧7', icon: ListOrdered },
]

/**
 * A small formatting editor for task notes. It edits HTML in the browser and hands back the
 * Markdown subset in core/notes.ts, so what's saved is plain text the Android app can read.
 */
export function NotesEditor({ value, onChange, maxLength, label, disabled }: {
  value: string; onChange: (md: string) => void; maxLength: number; label: string; disabled?: boolean
}) {
  const ref = useRef<HTMLDivElement>(null)
  const [active, setActive] = useState<Set<Command>>(new Set())
  const [empty, setEmpty] = useState(!value)

  // Fill once; after that the browser owns the content and we only read it back.
  useEffect(() => {
    if (ref.current) ref.current.innerHTML = notesToHtml(value)
    document.execCommand('defaultParagraphSeparator', false, 'div')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    const onSel = () => {
      const el = ref.current
      const sel = document.getSelection()
      if (!el || !sel?.anchorNode || !el.contains(sel.anchorNode)) return
      setActive(new Set(TOOLS.map((t) => t.cmd).filter((c) => document.queryCommandState(c))))
    }
    document.addEventListener('selectionchange', onSel)
    return () => document.removeEventListener('selectionchange', onSel)
  }, [])

  const sync = () => {
    const el = ref.current
    if (!el) return
    const md = htmlToNotes(el)
    setEmpty(md === '' && !el.querySelector('li'))
    onChange(md)
  }
  const run = (cmd: Command) => {
    ref.current?.focus()
    document.execCommand(cmd)
    sync()
    setActive(new Set(TOOLS.map((t) => t.cmd).filter((c) => document.queryCommandState(c))))
  }

  return (
    <div className={`notes-editor${disabled ? ' disabled' : ''}`}>
      <div className="notes-toolbar" role="toolbar" aria-label={t('Format notes')}>
        {TOOLS.map((tool) => (
          <button key={tool.cmd} type="button" className={active.has(tool.cmd) ? 'on' : ''} disabled={disabled}
            aria-label={t(tool.label)} aria-pressed={active.has(tool.cmd)} title={`${t(tool.label)} (${tool.keys})`}
            // Keep the text selected while clicking the button.
            onMouseDown={(e) => e.preventDefault()} onClick={() => run(tool.cmd)}>
            <tool.icon size={17} strokeWidth={2.4} />
          </button>
        ))}
        <span className={`notes-count${value.length > maxLength ? ' over' : ''}`} aria-live="polite">
          {value.length > maxLength * 0.8 ? `${value.length}/${maxLength}` : ''}
        </span>
      </div>
      <div ref={ref} className={`notes-area${empty ? ' empty' : ''}`} contentEditable={!disabled} suppressContentEditableWarning
        role="textbox" aria-multiline="true" aria-label={label} data-placeholder={t('Add details, steps or a checklist…')}
        onInput={sync}
        onKeyDown={(e) => {
          const mod = e.metaKey || e.ctrlKey
          if (!mod) return
          const k = e.key.toLowerCase()
          if (e.shiftKey && k === 'x') { e.preventDefault(); run('strikeThrough') }
          else if (e.shiftKey && (k === '8' || k === '*')) { e.preventDefault(); run('insertUnorderedList') }
          else if (e.shiftKey && (k === '7' || k === '&')) { e.preventDefault(); run('insertOrderedList') }
          else if (!e.shiftKey && (k === 'b' || k === 'i')) { e.preventDefault(); run(k === 'b' ? 'bold' : 'italic') }
        }}
        // Paste as plain text, so styles and fonts from other pages don't come along.
        onPaste={(e) => {
          e.preventDefault()
          document.execCommand('insertText', false, e.clipboardData.getData('text/plain'))
        }}
        onDrop={(e) => e.preventDefault()}
      />
    </div>
  )
}

function Runs({ spans }: { spans: Span[] }) {
  return <>{spans.map((s, i) => {
    let n: ReactNode = s.text
    if (s.strike) n = <s>{n}</s>
    if (s.italic) n = <em>{n}</em>
    if (s.bold) n = <strong>{n}</strong>
    return <span key={i}>{n}</span>
  })}</>
}

/** Formatted notes, read-only. Built from React elements: no HTML is injected. */
export function NotesView({ md, className }: { md: string; className?: string }) {
  return (
    <div className={`notes-view${className ? ` ${className}` : ''}`}>
      {parseNotes(md).map((b, i) => b.kind === 'p'
        ? <p key={i}>{b.spans.length ? <Runs spans={b.spans} /> : <br />}</p>
        : b.kind === 'ul'
          ? <ul key={i}>{b.items.map((it, j) => <li key={j}><Runs spans={it} /></li>)}</ul>
          : <ol key={i}>{b.items.map((it, j) => <li key={j}><Runs spans={it} /></li>)}</ol>)}
    </div>
  )
}
