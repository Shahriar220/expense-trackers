// Task notes are stored as a small, fixed subset of Markdown so both apps can read them:
//   **bold**   *italic*   ~~strikethrough~~   "- " bullet lines   "1. " numbered lines
// A backslash makes the next character literal (\* \~ \\ \-). Anything else is plain text.
// The Android twin is app/.../data/Notes.kt; keep the two in step.

export interface Span { text: string; bold: boolean; italic: boolean; strike: boolean }
export type Block =
  | { kind: 'p'; spans: Span[] }
  | { kind: 'ul' | 'ol'; items: Span[][] }

type Mark = 'bold' | 'italic' | 'strike'
type Token = { text: string } | { mark: Mark; raw: string }

function tokenize(line: string): Token[] {
  const out: Token[] = []
  let buf = ''
  const flush = () => { if (buf) { out.push({ text: buf }); buf = '' } }
  for (let i = 0; i < line.length; i++) {
    const c = line[i]
    if (c === '\\' && i + 1 < line.length) { buf += line[++i]; continue }
    if (c === '*' && line[i + 1] === '*') { flush(); out.push({ mark: 'bold', raw: '**' }); i++; continue }
    if (c === '*') { flush(); out.push({ mark: 'italic', raw: '*' }); continue }
    if (c === '~' && line[i + 1] === '~') { flush(); out.push({ mark: 'strike', raw: '~~' }); i++; continue }
    buf += c
  }
  flush()
  return out
}

/** One line of text into formatted runs. A marker with no partner stays as literal text. */
export function parseInline(line: string): Span[] {
  const tokens = tokenize(line)
  // An odd count means the last marker of that kind has no partner.
  const lonely = new Set<number>()
  for (const m of ['bold', 'italic', 'strike'] as Mark[]) {
    const at = tokens.flatMap((t, i) => ('mark' in t && t.mark === m ? [i] : []))
    if (at.length % 2) lonely.add(at[at.length - 1])
  }
  const on = { bold: false, italic: false, strike: false }
  const spans: Span[] = []
  const push = (text: string) => {
    const last = spans[spans.length - 1]
    if (last && last.bold === on.bold && last.italic === on.italic && last.strike === on.strike) last.text += text
    else spans.push({ text, ...on })
  }
  tokens.forEach((t, i) => {
    if ('text' in t) push(t.text)
    else if (lonely.has(i)) push(t.raw)
    else on[t.mark] = !on[t.mark]
  })
  return spans
}

const BULLET = /^[-•]\s/
const NUMBERED = /^\d+\.\s/

export function parseNotes(md: string): Block[] {
  if (!md) return []
  const blocks: Block[] = []
  for (const line of md.split('\n')) {
    const kind = BULLET.test(line) ? 'ul' : NUMBERED.test(line) ? 'ol' : 'p'
    if (kind === 'p') { blocks.push({ kind, spans: parseInline(line) }); continue }
    const item = parseInline(line.replace(kind === 'ul' ? BULLET : NUMBERED, ''))
    const last = blocks[blocks.length - 1]
    if (last && last.kind === kind) last.items.push(item)
    else blocks.push({ kind, items: [item] })
  }
  return blocks
}

const escapeMd = (s: string) => s.replace(/[\\*~]/g, (c) => `\\${c}`)

export function spansToMd(spans: Span[]): string {
  return spans.map((s) => {
    if (!s.text) return ''
    // Keep spaces outside the markers so "**word **" never happens.
    const [, lead, core, trail] = /^(\s*)([\s\S]*?)(\s*)$/.exec(s.text)!
    if (!core) return s.text
    const open = (s.bold ? '**' : '') + (s.italic ? '*' : '') + (s.strike ? '~~' : '')
    const close = (s.strike ? '~~' : '') + (s.italic ? '*' : '') + (s.bold ? '**' : '')
    return lead + open + escapeMd(core) + close + trail
  }).join('')
}

/** A paragraph that starts like a list item is escaped so it stays a paragraph. */
const guardLine = (md: string) => (BULLET.test(md) ? `\\${md}` : NUMBERED.test(md) ? md.replace('.', '\\.') : md)

export function blocksToMd(blocks: Block[]): string {
  const lines: string[] = []
  for (const b of blocks) {
    if (b.kind === 'p') lines.push(guardLine(spansToMd(b.spans)))
    else b.items.forEach((it, i) => lines.push(`${b.kind === 'ul' ? '- ' : `${i + 1}. `}${spansToMd(it)}`))
  }
  // Blank lines at the end are just the editor's empty last line.
  while (lines.length && lines[lines.length - 1].trim() === '') lines.pop()
  return lines.join('\n')
}

const spansText = (s: Span[]) => s.map((x) => x.text).join('')

/** Notes as one line of plain text, for list previews and search. */
export function plainNotes(md: string): string {
  return parseNotes(md).flatMap((b) => (b.kind === 'p' ? [spansText(b.spans)]
    : b.items.map((it, i) => `${b.kind === 'ul' ? '•' : `${i + 1}.`} ${spansText(it)}`)))
    .map((l) => l.trim()).filter(Boolean).join(' ')
}

// ---------------------------------------------------------------- HTML, for the editor

const escapeHtml = (s: string) => s.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]!))

function spansToHtml(spans: Span[]): string {
  return spans.map((s) => {
    let h = escapeHtml(s.text)
    if (s.strike) h = `<s>${h}</s>`
    if (s.italic) h = `<i>${h}</i>`
    if (s.bold) h = `<b>${h}</b>`
    return h
  }).join('')
}

/** Starting content for the editor. Every piece of text is escaped. */
export function notesToHtml(md: string): string {
  return parseNotes(md).map((b) => {
    if (b.kind === 'p') return `<div>${spansToHtml(b.spans) || '<br>'}</div>`
    return `<${b.kind}>${b.items.map((it) => `<li>${spansToHtml(it) || '<br>'}</li>`).join('')}</${b.kind}>`
  }).join('')
}

/** The parts of a DOM node this reads, so it can be tested without a browser. */
export interface NodeLike {
  nodeType: number
  nodeName: string
  textContent: string | null
  childNodes: ArrayLike<NodeLike>
  style?: { fontWeight?: string; fontStyle?: string; textDecorationLine?: string; textDecoration?: string }
}

const BLOCK_TAGS = new Set(['DIV', 'P', 'H1', 'H2', 'H3', 'H4', 'BLOCKQUOTE', 'PRE'])

/** Reads what the user typed in the editor back into Markdown. */
export function htmlToNotes(root: NodeLike): string {
  const blocks: Block[] = []
  let current: Span[] | null = null
  const fmt = { bold: false, italic: false, strike: false }

  const addText = (text: string, into: Span[]) => {
    const last = into[into.length - 1]
    if (last && last.bold === fmt.bold && last.italic === fmt.italic && last.strike === fmt.strike) last.text += text
    else into.push({ text, ...fmt })
  }
  const endParagraph = () => { if (current) { blocks.push({ kind: 'p', spans: current }); current = null } }

  const inline = (n: NodeLike, into: Span[]) => {
    if (n.nodeType === 3) { addText((n.textContent ?? '').replace(/\u00a0/g, ' '), into); return }
    if (n.nodeType !== 1) return
    const tag = n.nodeName.toUpperCase()
    const st = n.style ?? {}
    const saved = { ...fmt }
    if (tag === 'B' || tag === 'STRONG' || Number(st.fontWeight) >= 600 || st.fontWeight === 'bold') fmt.bold = true
    if (tag === 'I' || tag === 'EM' || st.fontStyle === 'italic') fmt.italic = true
    if (tag === 'S' || tag === 'STRIKE' || tag === 'DEL' || /line-through/.test(`${st.textDecorationLine ?? ''} ${st.textDecoration ?? ''}`)) fmt.strike = true
    Array.from(n.childNodes).forEach((c) => inline(c, into))
    Object.assign(fmt, saved)
  }

  const listItems = (list: NodeLike): Span[][] => Array.from(list.childNodes).flatMap((li) => {
    if (li.nodeType !== 1) return []
    const own: Span[] = []
    const nested: Span[][] = []
    Array.from(li.childNodes).forEach((c) => {
      const t = c.nodeName.toUpperCase()
      if (t === 'UL' || t === 'OL') nested.push(...listItems(c))   // nested lists are flattened
      else if (t !== 'BR') inline(c, own)
    })
    return [own, ...nested]
  })

  const block = (n: NodeLike) => {
    const tag = n.nodeType === 1 ? n.nodeName.toUpperCase() : ''
    if (tag === 'UL' || tag === 'OL') {
      endParagraph()
      const items = listItems(n)
      const kind = tag === 'UL' ? 'ul' : 'ol'
      const last = blocks[blocks.length - 1]
      if (last && last.kind === kind) last.items.push(...items)
      else blocks.push({ kind, items })
    } else if (tag === 'BR') {
      if (!current) current = []
      endParagraph()
    } else if (BLOCK_TAGS.has(tag)) {
      endParagraph()
      const kids = Array.from(n.childNodes)
      // "<div><br></div>" is how browsers write an empty line: one empty paragraph, not two.
      if (kids.length === 1 && kids[0].nodeName.toUpperCase() === 'BR') { blocks.push({ kind: 'p', spans: [] }); return }
      kids.forEach(block)
      endParagraph()
    } else {
      if (!current) current = []
      inline(n, current)
    }
  }

  Array.from(root.childNodes).forEach(block)
  endParagraph()
  return blocksToMd(blocks)
}
