// The latest Android APK. CI publishes it as a GitHub Release with a fixed tag, deleting the
// previous one first, so this link always points to the newest build and never changes.
import { useEffect, useState } from 'react'

export const APK_REPO = 'Shahriar220/expense-trackers'
export const APK_TAG = 'android-latest'
export const APK_FILE = 'expense-tracker.apk'
export const APK_URL = `https://github.com/${APK_REPO}/releases/download/${APK_TAG}/${APK_FILE}`

export interface ApkInfo {
  version: string // "1.42"
  date: string // ISO time it was published
  size: number // bytes
}

/** 'loading' → checking; null → no APK published yet; 'unknown' → couldn't check (offline, rate limit). */
export type ApkState = ApkInfo | null | 'loading' | 'unknown'

const CACHE_KEY = 'expense-tracker.apk'
const CACHE_MS = 30 * 60 * 1000

export async function fetchApkInfo(): Promise<ApkInfo | null | 'unknown'> {
  try {
    const cached = JSON.parse(sessionStorage.getItem(CACHE_KEY) ?? 'null') as { at: number; info: ApkInfo | null } | null
    if (cached && Date.now() - cached.at < CACHE_MS) return cached.info
  } catch { /* ignore a bad cache */ }

  try {
    const res = await fetch(`https://api.github.com/repos/${APK_REPO}/releases/tags/${APK_TAG}`, {
      headers: { Accept: 'application/vnd.github+json' },
    })
    if (res.status === 404) return remember(null)
    if (!res.ok) return 'unknown'
    const r = (await res.json()) as { name?: string; tag_name: string; published_at: string; assets: { name: string; size: number }[] }
    const asset = r.assets.find((a) => a.name === APK_FILE)
    if (!asset) return remember(null)
    const version = (r.name ?? '').match(/\d+(\.\d+)+/)?.[0] ?? ''
    return remember({ version, date: r.published_at, size: asset.size })
  } catch {
    return 'unknown'
  }
}

function remember(info: ApkInfo | null): ApkInfo | null {
  try { sessionStorage.setItem(CACHE_KEY, JSON.stringify({ at: Date.now(), info })) } catch { /* private mode */ }
  return info
}

export function useApkInfo(): ApkState {
  const [state, setState] = useState<ApkState>('loading')
  useEffect(() => {
    let live = true
    fetchApkInfo().then((s) => { if (live) setState(s) })
    return () => { live = false }
  }, [])
  return state
}

export const isAndroid = () => /android/i.test(navigator.userAgent)
