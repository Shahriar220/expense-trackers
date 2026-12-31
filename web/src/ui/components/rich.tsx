import { Fragment, type ReactNode } from 'react'
import { parts } from '../../core/i18n'

/** Like t(), but the arguments are elements: rich('{0} pays {1}', <b>…</b>, <b>…</b>). */
export const rich = (key: string, ...args: ReactNode[]) =>
  parts(key).map((p, i) => <Fragment key={i}>{typeof p === 'number' ? <bdi>{args[p]}</bdi> : p}</Fragment>)
