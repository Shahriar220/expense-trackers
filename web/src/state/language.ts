// Loads the chosen language, or the browser's own when none is chosen, and keeps <html> in step.
import { useEffect, useSyncExternalStore } from 'react'
import { isRtl, language, onLanguageChange, pickLanguage, setLanguage, type Catalogue, type Lang } from '../core/i18n'
import { useSettings, type Settings } from './settings'

// Each language is its own file, downloaded only when used.
const FILES: Record<Exclude<Lang, 'en'>, () => Promise<{ default: Catalogue }>> = {
  bn: () => import('../../../i18n/bn.json'),
  ar: () => import('../../../i18n/ar.json'),
  hi: () => import('../../../i18n/hi.json'),
  ur: () => import('../../../i18n/ur.json'),
  es: () => import('../../../i18n/es.json'),
}

let wanted = 0

export async function applyLanguage(choice: Settings['language']) {
  const mine = ++wanted
  const lang = choice === 'system' ? pickLanguage(navigator.languages) : choice
  try {
    const catalogue = lang === 'en' ? {} : (await FILES[lang]()).default
    if (mine !== wanted) return
    if (lang !== language()) setLanguage(lang, catalogue)
  } catch (e) {
    console.warn(`Couldn't load the ${lang} text; keeping the current language.`, e)
  }
  document.documentElement.lang = language()
  document.documentElement.dir = isRtl() ? 'rtl' : 'ltr'
}

/** The language on screen now. Follows the setting, also when another tab changes it. */
export function useLanguage(): Lang {
  const { language: choice } = useSettings()
  useEffect(() => { void applyLanguage(choice) }, [choice])
  return useSyncExternalStore(onLanguageChange, language)
}
