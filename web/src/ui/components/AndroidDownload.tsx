import { Download, Smartphone } from 'lucide-react'
import { APK_URL, isAndroid, useApkInfo } from '../../data/apk'
import { localDigits, locale, t } from '../../core/i18n'

const sizeOf = (bytes: number) => localDigits(`${(bytes / 1024 / 1024).toFixed(1)} MB`)
const dateOf = (iso: string) => new Date(iso).toLocaleDateString(locale(), { day: 'numeric', month: 'short', year: 'numeric' })

/** "Get the Android app" card: always the newest APK, with its version, size and date. */
export function AndroidDownload() {
  const info = useApkInfo()
  const onAndroid = isAndroid()

  const details =
    info === 'loading' ? t('Checking the latest version…')
      : info === 'unknown' ? t('Latest version')
        : info ? [info.version && t('Version {0}', localDigits(info.version)), sizeOf(info.size), t('updated {0}', dateOf(info.date))].filter(Boolean).join(' · ')
          : t('The first Android build is on its way.')

  return (
    <div className="card apk-card">
      <div className="hstack" style={{ alignItems: 'flex-start' }}>
        <span className="cat-icon" style={{ background: 'color-mix(in srgb, var(--primary) 14%, transparent)', color: 'var(--primary)' }}>
          <Smartphone size={20} />
        </span>
        <div className="grow">
          <b style={{ display: 'block' }}>{t('Get the Android app')}</b>
          <span className="hint" aria-live="polite">{details}</span>
        </div>
      </div>
      {info !== null && (
        <a className={`btn block${onAndroid ? '' : ' tonal'}`} href={APK_URL} rel="noopener" download>
          <Download size={18} />{t('Download APK')}
        </a>
      )}
      <p className="hint" style={{ margin: 0 }}>
        {onAndroid
          ? t('After it downloads, open it and allow “Install unknown apps” if Android asks. Updates install over the old version, and your data stays.')
          : t('Open this page on your Android phone to install it, or send the file to your phone.')}
      </p>
    </div>
  )
}
