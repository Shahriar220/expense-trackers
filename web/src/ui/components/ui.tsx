import {
  Baby, Briefcase, Car, ChevronLeft, ChevronRight, Clapperboard, Coffee, Dumbbell, Ellipsis, Eye, Flower2, Gift,
  GraduationCap, HeartPulse, House, PawPrint, PiggyBank, Plane, Shield, ShoppingBag, ShoppingCart, Smartphone,
  Star, Store, Tag, TrendingUp, Users, UserPlus, UtensilsCrossed, Wrench, X, Zap, SlidersHorizontal, ChevronDown,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useId, useRef, type ReactNode } from 'react'
import { categoryName, cssColor, type Category } from '../../core/categories'
import { monthLabel, currentMonth } from '../../core/dates'
import { initials, signed } from '../../core/format'
import { category, memberName, txLabel, type Book, type Transaction } from '../../core/models'
import { ROLES, type Access, type RoleKey } from '../../core/roles'
import { useApp } from '../../state/app'
import { t } from '../../core/i18n'

export const CATEGORY_ICONS: Record<string, LucideIcon> = {
  restaurant: UtensilsCrossed, cart: ShoppingCart, car: Car, bolt: Zap, home: House, bag: ShoppingBag,
  health: HeartPulse, school: GraduationCap, movie: Clapperboard, flight: Plane, child: Baby, gift: Gift,
  spa: Flower2, work: Briefcase, store: Store, trending: TrendingUp, savings: PiggyBank, pets: PawPrint,
  fitness: Dumbbell, phone: Smartphone, coffee: Coffee, build: Wrench, more: Ellipsis, label: Tag,
}

export function CategoryIcon({ c, size = 42 }: { c: Category; size?: number }) {
  const Icon = CATEGORY_ICONS[c.icon] ?? Tag
  const color = cssColor(c.color)
  return (
    <span className="cat-icon" style={{ width: size, height: size, background: `color-mix(in srgb, ${color} 18%, transparent)`, color }}>
      <Icon size={size * 0.48} strokeWidth={2.2} />
    </span>
  )
}

const AVATAR_COLORS = ['#0E7C86', '#D9604C', '#6E5FD3', '#2E8B57', '#5458D8', '#C2185B', '#E59A3B', '#0277BD']
export function Avatar({ name, id, photo, small }: { name: string; id: string; photo?: string | null; small?: boolean }) {
  const cls = `avatar${small ? ' sm' : ''}`
  if (photo) return <img className={cls} src={photo} alt="" referrerPolicy="no-referrer" />
  const hash = [...id].reduce((h, ch) => (h * 31 + ch.charCodeAt(0)) >>> 0, 7)
  return <span className={cls} style={{ background: AVATAR_COLORS[hash % AVATAR_COLORS.length] }} aria-hidden>{initials(name)}</span>
}

export function AppLogo({ size = 40, className }: { size?: number; className?: string }) {
  return <img src="/logo.svg" width={size} height={size} alt="" className={className} style={{ borderRadius: size * 0.28 }} />
}

export function Loading({ label = t('Loading…') }: { label?: string }) {
  return (
    <div className="center" role="status">
      <div className="stack" style={{ alignItems: 'center' }}>
        <AppLogo size={72} className="logo-pulse" />
        <span className="muted">{label}</span>
      </div>
    </div>
  )
}

/** Bottom sheet on phones, dialog on wider screens. Escape and the backdrop close it. */
export function Sheet({ title, subtitle, onClose, children, icon }: {
  title: string; subtitle?: ReactNode; onClose: () => void; children: ReactNode; icon?: ReactNode
}) {
  const id = useId()
  const ref = useRef<HTMLDivElement>(null)
  const close = useRef(onClose)
  useEffect(() => { close.current = onClose })
  useEffect(() => {
    const prev = document.activeElement as HTMLElement | null
    const first = ref.current?.querySelector<HTMLElement>('input, textarea, select, button:not(.icon-btn)')
    first?.focus()
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') close.current() }
    document.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    return () => {
      document.removeEventListener('keydown', onKey)
      document.body.style.overflow = ''
      prev?.focus?.()
    }
  }, [])
  return (
    <div className="scrim" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose() }}>
      <div className="sheet" role="dialog" aria-modal="true" aria-labelledby={id} ref={ref}>
        <div className="handle" />
        <div className="sheet-head">
          {icon}
          <div className="grow">
            <h2 id={id}>{title}</h2>
            {subtitle && <p>{subtitle}</p>}
          </div>
          <button className="icon-btn" onClick={onClose} aria-label={t('Close')}><X size={20} /></button>
        </div>
        <div className="sheet-body">{children}</div>
      </div>
    </div>
  )
}

export function Confirm({ title, text, confirm, danger, onConfirm, onClose }: {
  title: string; text: ReactNode; confirm: string; danger?: boolean; onConfirm: () => void; onClose: () => void
}) {
  return (
    <Sheet title={title} onClose={onClose}>
      <p className="muted">{text}</p>
      <div className="sheet-actions">
        <button className="btn text" onClick={onClose}>{t('Cancel')}</button>
        <button className={`btn${danger ? ' danger' : ''}`} onClick={() => { onConfirm(); onClose() }}>{confirm}</button>
      </div>
    </Sheet>
  )
}

export function Toasts() {
  const { toasts, dismissToast } = useApp()
  return (
    <div className="toasts" aria-live="polite">
      {toasts.map((m) => (
        <div key={m.id} className="toast">
          <span>{m.text}</span>
          {m.action && <button onClick={() => { m.action?.(); dismissToast(m.id) }}>{m.actionLabel}</button>}
        </div>
      ))}
    </div>
  )
}

export function Switch({ checked, onChange, label }: { checked: boolean; onChange: (v: boolean) => void; label: string }) {
  return (
    <label className="switch">
      <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} aria-label={label} />
      <span />
    </label>
  )
}

export function MonthSwitcher() {
  const { month, shiftMonth, setMonth } = useApp()
  return (
    <div className="month-switch">
      <button className="icon-btn" onClick={() => shiftMonth(-1)} aria-label={t('Previous month')}><ChevronLeft size={18} /></button>
      <b onDoubleClick={() => setMonth(currentMonth())} title={t('Double-click for this month')}>{monthLabel(month)}</b>
      <button className="icon-btn" onClick={() => shiftMonth(1)} aria-label={t('Next month')} disabled={month >= currentMonth()} style={{ opacity: month >= currentMonth() ? 0.3 : 1 }}>
        <ChevronRight size={18} />
      </button>
    </div>
  )
}

export function SectionTitle({ children, action }: { children: ReactNode; action?: ReactNode }) {
  return <div className="section-title"><h2>{children}</h2>{action}</div>
}

export function Progress({ ratio }: { ratio: number }) {
  return (
    <div className={`progress${ratio >= 1 ? ' over' : ratio >= 0.8 ? ' warn' : ''}`} role="progressbar" aria-valuenow={Math.round(ratio * 100)} aria-valuemin={0} aria-valuemax={100}>
      <i style={{ width: `${Math.min(100, ratio * 100)}%` }} />
    </div>
  )
}

export function Empty({ emoji, title, text, children }: { emoji: string; title: string; text?: string; children?: ReactNode }) {
  return (
    <div className="empty">
      <div className="em" aria-hidden>{emoji}</div>
      <h3>{title}</h3>
      {text && <p>{text}</p>}
      {children}
    </div>
  )
}

export const ROLE_ICONS: Record<RoleKey, LucideIcon> = {
  owner: Star, admin: Shield, member: Users, contributor: UserPlus, viewer: Eye, custom: SlidersHorizontal,
}

export function RoleChip({ access, onClick }: { access: Access; onClick?: () => void }) {
  const Icon = ROLE_ICONS[access.role]
  const body = <><Icon size={14} />{t(ROLES[access.role].label)}{onClick && <ChevronDown size={14} />}</>
  return onClick
    ? <button type="button" className="role-chip" onClick={onClick} aria-label={t('Role: {0}. Change', t(ROLES[access.role].label))}>{body}</button>
    : <span className="role-chip">{body}</span>
}

export function TxRow({ b, t: tx, onClick }: { b: Book; t: Transaction; onClick: () => void }) {
  const c = category(b, tx.categoryId)
  const settlement = tx.type === 'settlement'
  const sub = settlement
    ? t('Settle-up · {0}', t(tx.paymentMethod))
    : [categoryName(c), b.splitMode ? t('paid by {0}', memberName(b, tx.paidBy)) : b.memberIds.length > 1 ? tx.createdByName : '', t(tx.paymentMethod)]
      .filter(Boolean).join(' · ')
  return (
    <button className="row" onClick={onClick}>
      {settlement ? <span className="cat-icon" style={{ background: 'var(--surface-2)', color: 'var(--on-2)' }}>⇄</span> : <CategoryIcon c={c} />}
      <span className="grow">
        <span className="title" style={{ display: 'block' }}>{txLabel(b, tx)}</span>
        <span className="sub" style={{ display: 'block' }}>{sub}</span>
      </span>
      <span className={`amt ${tx.type === 'income' ? 'income' : settlement ? '' : 'expense'}`}>
        {signed(tx.type === 'income' ? '+' : settlement ? '' : '−', tx.amount, b.currency)}
      </span>
    </button>
  )
}
