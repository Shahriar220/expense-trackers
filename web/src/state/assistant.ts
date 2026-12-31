// The assistant's chat and its model: the web twin of assistant/AssistantController.kt. Lives outside
// React so the chat and a running download survive moving between screens.
import { useSyncExternalStore } from 'react'
import { MAX_HISTORY, ask } from '../core/assistant'
import { todayIso } from '../core/dates'
import type { Book, Transaction } from '../core/models'
import type { DraftEntry } from '../core/quickEntry'
import * as llm from '../data/llm'
import * as repo from '../data/repo'
import { t } from '../core/i18n'

export interface ChatItem { id: number; fromUser: boolean; text: string; draft: DraftEntry | null }

/** `none`: not downloaded, the built-in rules answer. `idle`: downloaded, not in memory. */
export type ModelState =
  | { kind: 'checking' | 'none' | 'idle' | 'loading' | 'ready' }
  | { kind: 'unsupported' | 'failed'; reason: string }
  | { kind: 'downloading'; ratio: number }

interface AssistantState { chat: ChatItem[]; busy: boolean; model: ModelState }

let state: AssistantState = { chat: [], busy: false, model: { kind: 'checking' } }
const listeners = new Set<() => void>()
const set = (patch: Partial<AssistantState>) => { state = { ...state, ...patch }; listeners.forEach((l) => l()) }

export function useAssistant(): AssistantState {
  return useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l) }, () => state)
}

const reasonOf = (e: unknown) => (e instanceof Error ? e.message : String(e))

// ---------------------------------------------------------------- the model

let engine: llm.LoadedModel | null = null
let abort: AbortController | null = null
let release: ReturnType<typeof setTimeout> | undefined
let screenOpen = false

/** The screen opened: finds out what this browser can do, and loads the model if it's here. */
export async function open() {
  screenOpen = true
  clearTimeout(release)
  if (state.model.kind === 'checking') {
    try {
      const reason = await llm.whyUnsupported()
      set({ model: reason ? { kind: 'unsupported', reason } : { kind: (await llm.isDownloaded()) ? 'idle' : 'none' } })
    } catch (e) {
      set({ model: { kind: 'unsupported', reason: t("The smarter model isn't available here ({0}).", reasonOf(e)) } })
    }
  }
  if (screenOpen && state.model.kind === 'idle') await loadModel()
}

/** The screen closed. The model uses about 2 GB of graphics memory, so it's released after a minute. */
export function close() {
  screenOpen = false
  clearTimeout(release)
  release = setTimeout(releaseIfIdle, 60_000)
}

function releaseIfIdle() {
  if (screenOpen) return
  if (state.busy) { release = setTimeout(releaseIfIdle, 10_000); return }
  void unload()
}

async function unload() {
  const e = engine
  engine = null
  if (state.model.kind === 'ready') set({ model: { kind: 'idle' } })
  await e?.close().catch(() => undefined)
}

async function loadModel() {
  set({ model: { kind: 'loading' } })
  try {
    engine = await llm.load()
    set({ model: { kind: 'ready' } })
    if (!screenOpen) close()
  } catch (e) {
    set({ model: { kind: 'failed', reason: t("The model couldn't start ({0}). Basic answers still work.", reasonOf(e)) } })
  }
}

export async function downloadModel() {
  if (state.model.kind !== 'none' && state.model.kind !== 'failed') return
  const mine = new AbortController()
  abort = mine
  let shown = 0
  set({ model: { kind: 'downloading', ratio: 0 } })
  try {
    await llm.download((ratio) => {
      if (mine.signal.aborted || ratio - shown < 0.002) return
      shown = ratio
      set({ model: { kind: 'downloading', ratio } })
    }, mine.signal)
  } catch (e) {
    set({ model: mine.signal.aborted ? { kind: 'none' } : { kind: 'failed', reason: e instanceof TypeError ? t('The download stopped. Check your connection and try again.') : t('The download stopped. {0}', reasonOf(e)) } })
    return
  }
  set({ model: { kind: 'idle' } })
  if (screenOpen) await loadModel()
}

export const cancelDownload = () => abort?.abort()

/** Frees the space. Questions then use the built-in rules. */
export async function removeModel() {
  await unload()
  await llm.remove()
  set({ model: { kind: 'none' } })
}

// ---------------------------------------------------------------- the chat

let nextId = 0
let owner = ''
let cache: { bookId: string; live: unknown; at: number; txs: Transaction[] } | null = null

/** Each person and book has its own chat, so nothing carries over after a switch or a sign-out. */
export function startChatFor(key: string) {
  if (key === owner) return
  owner = key
  cache = null
  set({ chat: [], busy: false })
}

export const clearChat = () => set({ chat: [] })

/**
 * All of the book's entries, kept briefly so follow-up questions are instant. `live` is the app's live
 * list: when it changes, for example after saving a draft, the entries are read again.
 */
async function entriesOf(bookId: string, live: unknown): Promise<Transaction[]> {
  if (cache && cache.bookId === bookId && cache.live === live && Date.now() - cache.at < 60_000) return cache.txs
  const txs = await repo.getAll(bookId)
  cache = { bookId, live, at: Date.now(), txs }
  return txs
}

/** `shown` is what appears in the chat, when it differs from the question the rules read (a translated suggestion). */
export async function sendMessage(text: string, book: Book, myUid: string | null, live: unknown, shown = text) {
  const q = text.trim()
  if (!q || state.busy) return
  const mine = owner
  const history = state.chat.slice(-MAX_HISTORY).map(({ fromUser, text: t }) => ({ fromUser, text: t }))
  const add = (item: Omit<ChatItem, 'id'>, busy: boolean) => set({ chat: [...state.chat, { id: nextId++, ...item }], busy })
  add({ fromUser: true, text: shown.trim(), draft: null }, true)
  let answer: { text: string; draft: DraftEntry | null }
  try {
    answer = await ask(engine, q, history, { book, txs: await entriesOf(book.id, live), myUid, today: todayIso() })
  } catch {
    answer = { text: t("Sorry, I couldn't read this book's entries right now. Check your connection and try again."), draft: null }
  }
  if (mine === owner) add({ fromUser: false, text: answer.text, draft: answer.draft }, false)
}
