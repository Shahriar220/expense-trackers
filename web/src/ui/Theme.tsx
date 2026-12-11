import { useEffect, useSyncExternalStore } from 'react'
import { PALETTES, useSettings } from '../state/settings'

const media = window.matchMedia('(prefers-color-scheme: dark)')
const subscribe = (cb: () => void) => { media.addEventListener('change', cb); return () => media.removeEventListener('change', cb) }

export function useIsDark() {
  const { theme } = useSettings()
  const systemDark = useSyncExternalStore(subscribe, () => media.matches)
  return theme === 'dark' || (theme === 'system' && systemDark)
}

/** Applies the chosen palette and light/dark mode as CSS variables on <html>. */
export function Theme() {
  const { palette } = useSettings()
  const dark = useIsDark()
  useEffect(() => {
    const p = PALETTES[palette] ?? PALETTES.OCEAN
    const root = document.documentElement
    root.classList.toggle('dark', dark)
    const g = dark ? p.gradientDark : p.gradient
    root.style.setProperty('--primary', dark ? p.primaryDark : p.primary)
    root.style.setProperty('--primary-dark', p.primaryDark)
    root.style.setProperty('--secondary', dark ? p.secondaryDark : p.secondary)
    root.style.setProperty('--tertiary', p.tertiary)
    g.forEach((c, i) => root.style.setProperty(`--grad-${i + 1}`, c))
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', g[1])
  }, [palette, dark])
  return null
}
