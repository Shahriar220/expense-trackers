// Per-browser preferences (the phone keeps these in DataStore).
import { useSyncExternalStore } from 'react'
import type { Lang } from '../core/i18n'

export type ThemeMode = 'system' | 'light' | 'dark'

export interface Settings {
  /** 'system' follows the browser's language. */
  language: 'system' | Lang
  theme: ThemeMode
  palette: PaletteName
  currentBookId: string | null
  notifyNew: boolean
  notifyBudget: boolean
  notifyRecurring: boolean
  /** Web push via Firebase Cloud Messaging (needs the Cloud Function deployed). */
  serverPush: boolean
}

export type PaletteName = 'OCEAN' | 'SUNSET' | 'LAVENDER' | 'FOREST' | 'MIDNIGHT'

export interface Palette {
  label: string
  primary: string; primaryDark: string
  secondary: string; secondaryDark: string
  tertiary: string
  gradient: string[]; gradientDark: string[]
}

// Same palettes as ui/theme/Color.kt.
export const PALETTES: Record<PaletteName, Palette> = {
  OCEAN: { label: 'Ocean', primary: '#0E7C86', primaryDark: '#6FD3D8', secondary: '#3B82F6', secondaryDark: '#93C5FD', tertiary: '#F2766B', gradient: ['#0F766E', '#0E7490', '#4F7CEC'], gradientDark: ['#115E59', '#155E75', '#3B5BB5'] },
  SUNSET: { label: 'Sunset', primary: '#D9604C', primaryDark: '#FFA594', secondary: '#E59A3B', secondaryDark: '#FFCB80', tertiary: '#8B5CF6', gradient: ['#E76F51', '#F08A5D', '#F4A261'], gradientDark: ['#B04A3A', '#C0643F', '#C07D3E'] },
  LAVENDER: { label: 'Lavender', primary: '#6E5FD3', primaryDark: '#B9AEFF', secondary: '#D36BA6', secondaryDark: '#F5A8D2', tertiary: '#14B8A6', gradient: ['#6E5FD3', '#9272D8', '#D47FB4'], gradientDark: ['#4C3FA6', '#6A4FAE', '#9C5584'] },
  FOREST: { label: 'Forest', primary: '#2E8B57', primaryDark: '#86D9A8', secondary: '#7BA23F', secondaryDark: '#C2E08A', tertiary: '#E07A5F', gradient: ['#1F7A54', '#2E9A68', '#7FB95A'], gradientDark: ['#175C40', '#22704D', '#5A8540'] },
  MIDNIGHT: { label: 'Midnight', primary: '#5458D8', primaryDark: '#A8ABFF', secondary: '#8B5CF6', secondaryDark: '#C4B5FD', tertiary: '#F472B6', gradient: ['#3F3DB8', '#5B5BD6', '#8B5CF6'], gradientDark: ['#2E2C8A', '#4342A6', '#6A46B8'] },
}

const KEY = 'expense-tracker.settings'
const DEFAULTS: Settings = {
  language: 'system', theme: 'system', palette: 'OCEAN', currentBookId: null,
  notifyNew: true, notifyBudget: true, notifyRecurring: true, serverPush: false,
}

function load(): Settings {
  try {
    return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(KEY) ?? '{}') }
  } catch {
    return DEFAULTS
  }
}

let current = load()
const listeners = new Set<() => void>()

export function updateSettings(patch: Partial<Settings>) {
  current = { ...current, ...patch }
  localStorage.setItem(KEY, JSON.stringify(current))
  listeners.forEach((l) => l())
}

// Keep tabs in step.
window.addEventListener('storage', (e) => {
  if (e.key === KEY) { current = load(); listeners.forEach((l) => l()) }
})

export const getSettings = () => current

export function useSettings(): Settings {
  return useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l) }, () => current)
}

/** Budget alerts fire once per book/category/month/level, like BudgetAlerts.kt. */
export function markAlertOnce(key: string): boolean {
  const k = 'expense-tracker.alerts'
  const seen: string[] = JSON.parse(localStorage.getItem(k) ?? '[]')
  if (seen.includes(key)) return false
  localStorage.setItem(k, JSON.stringify([...seen.slice(-200), key]))
  return true
}
