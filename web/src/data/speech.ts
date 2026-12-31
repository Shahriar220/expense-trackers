// The browser's own speech recognition: free, no key. Chrome, Edge and Safari have it; Firefox doesn't.
// TypeScript's DOM library has no types for the constructor, so the parts used here are declared.
import { msg, speechLocale, t } from '../core/i18n'

interface Recognition {
  lang: string
  interimResults: boolean
  onresult: ((e: { results: ArrayLike<ArrayLike<{ transcript: string }> & { isFinal: boolean }> }) => void) | null
  onerror: ((e: { error: string }) => void) | null
  onend: (() => void) | null
  start(): void
  stop(): void
  abort(): void
}
type Ctor = new () => Recognition

const w = window as unknown as { SpeechRecognition?: Ctor; webkitSpeechRecognition?: Ctor }
const SpeechRecognition = w.SpeechRecognition ?? w.webkitSpeechRecognition

export const speechSupported = Boolean(SpeechRecognition)

const ERRORS: Record<string, string> = {
  'not-allowed': msg('The microphone is blocked. Allow it for this site in your browser settings.'),
  'service-not-allowed': msg('Voice input is turned off in this browser. Try Chrome or Safari, or type it instead.'),
  'audio-capture': msg('No microphone was found.'),
  network: msg("Your browser couldn't reach its speech service. Check your connection, or try Chrome or Safari."),
  'language-not-supported': msg("Your browser can't recognise speech in its current language."),
}
const NOT_HEARD = msg("Didn't catch that. Tap the microphone and try again.")

export interface Listener {
  /** What has been heard so far, while still listening. */
  onInterim: (text: string) => void
  /** Called once: with the text, or an error to show, or neither after a cancel. */
  onDone: (text: string | null, error: string | null) => void
}

/** Listens for one sentence. `stop` finishes with what was heard; `cancel` discards it silently. */
export function listen({ onInterim, onDone }: Listener): { stop: () => void; cancel: () => void } {
  const r = new SpeechRecognition!()
  let heard = ''
  let error: string | null = null
  let done = false
  const finish = (text: string | null, err: string | null) => {
    if (done) return
    done = true
    onDone(text, err)
  }
  r.lang = speechLocale()
  r.interimResults = true
  r.onresult = (e) => {
    heard = Array.from(e.results, (x) => x[0].transcript).join(' ').replace(/\s+/g, ' ').trim()
    if (!done) onInterim(heard)
  }
  r.onerror = (e) => { error = t(ERRORS[e.error] ?? NOT_HEARD) }
  // Always fires last, also after an error.
  r.onend = () => finish(error ? null : heard || null, error ?? (heard ? null : t(NOT_HEARD)))
  try {
    r.start()
  } catch {
    finish(null, t(NOT_HEARD))
  }
  return { stop: () => r.stop(), cancel: () => { done = true; r.abort() } }
}
