import { Download, Smartphone } from 'lucide-react'
import { APK_URL, isAndroid, useApkInfo } from '../../data/apk'

const sizeOf = (bytes: number) => `${(bytes / 1024 / 1024).toFixed(1)} MB`
const dateOf = (iso: string) => new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })

/** "Get the Android app" card: always the newest APK, with its version, size and date. */
export function AndroidDownload() {
  const info = useApkInfo()
  const onAndroid = isAndroid()

  const details =
    info === 'loading' ? 'Checking the latest version…'
      : info === 'unknown' ? 'Latest version'
        : info ? [info.version && `Version ${info.version}`, sizeOf(info.size), `updated ${dateOf(info.date)}`].filter(Boolean).join(' · ')
          : 'The first Android build is on its way.'

  return (
    <div className="card apk-card">
      <div className="hstack" style={{ alignItems: 'flex-start' }}>
        <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}>
          <Smartphone size={20} />
        </span>
        <div className="grow">
          <b style={{ display: 'block' }}>Get the Android app</b>
          <span className="hint" aria-live="polite">{details}</span>
        </div>
      </div>
      {info !== null && (
        <a className={`btn block${onAndroid ? '' : ' tonal'}`} href={APK_URL} rel="noopener" download>
          <Download size={18} />Download APK
        </a>
      )}
      <p className="hint" style={{ margin: 0 }}>
        {onAndroid
          ? 'After it downloads, open it and allow “Install unknown apps” if Android asks. Updates install over the old version, and your data stays.'
          : 'Open this page on your Android phone to install it, or send the file to your phone.'}
      </p>
    </div>
  )
}
