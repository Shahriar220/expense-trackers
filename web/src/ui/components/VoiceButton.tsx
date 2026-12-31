import { Mic, Square } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { listen, speechSupported } from '../../data/speech'
import { useApp } from '../../state/app'
import { t } from '../../core/i18n'

/**
 * A microphone button that turns one spoken sentence into text. Renders nothing in browsers without
 * speech recognition. `onInterim` gets the words as they are heard, and null once listening ends.
 */
export function VoiceButton({ onText, onInterim, disabled }: {
  onText: (text: string) => void
  onInterim?: (text: string | null) => void
  disabled?: boolean
}) {
  const { send } = useApp()
  const [listening, setListening] = useState(false)
  const session = useRef<ReturnType<typeof listen> | null>(null)
  useEffect(() => () => session.current?.cancel(), [])
  if (!speechSupported) return null

  const toggle = () => {
    if (listening) { session.current?.stop(); return }
    setListening(true)
    onInterim?.('')
    session.current = listen({
      onInterim: (t) => onInterim?.(t),
      onDone: (text, error) => {
        setListening(false)
        onInterim?.(null)
        if (error) send(error)
        else if (text) onText(text)
      },
    })
  }

  return (
    <button type="button" className={`icon-btn mic${listening ? ' on' : ''}`} onClick={toggle} disabled={disabled}
      aria-label={listening ? t('Stop listening') : t('Speak')} aria-pressed={listening}>
      {listening ? <Square size={16} fill="currentColor" /> : <Mic size={20} />}
    </button>
  )
}
