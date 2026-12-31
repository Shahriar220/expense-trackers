import { Languages } from 'lucide-react'
import { LANGUAGES, t } from '../../core/i18n'
import { updateSettings, useSettings, type Settings } from '../../state/settings'

/** Every language is written in its own script, so people can find theirs whatever is on screen. */
export function LanguagePicker() {
  const { language } = useSettings()
  return (
    <label className="language-picker">
      <Languages size={18} aria-hidden />
      <select className="input" value={language} aria-label={t('Language')}
        onChange={(e) => updateSettings({ language: e.target.value as Settings['language'] })}>
        <option value="system">{t('Same as this device')}</option>
        {LANGUAGES.map((l) => <option key={l.code} value={l.code} lang={l.code}>{l.name}</option>)}
      </select>
    </label>
  )
}
