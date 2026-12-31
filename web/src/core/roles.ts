// Mirrors app/.../data/Roles.kt. Keys are shared with firestore.rules: keep all three in step.
import { t } from './i18n'


export const PERMISSIONS = [
  'addExpense', 'editExpense', 'deleteExpense',
  'addIncome', 'editIncome', 'deleteIncome',
  'manageBook', 'manageMembers',
] as const
export type Permission = (typeof PERMISSIONS)[number]

export const PERMISSION_LABEL: Record<Permission, string> = {
  addExpense: 'Add',
  editExpense: "Edit anyone's",
  deleteExpense: "Delete anyone's",
  addIncome: 'Add',
  editIncome: "Edit anyone's",
  deleteIncome: "Delete anyone's",
  manageBook: 'Budgets, categories, recurring and book settings',
  manageMembers: 'Invite people, remove members and change roles',
}

export const EXPENSE_PERMS: Permission[] = ['addExpense', 'editExpense', 'deleteExpense']
export const INCOME_PERMS: Permission[] = ['addIncome', 'editIncome', 'deleteIncome']
export const BOOK_PERMS: Permission[] = ['manageBook', 'manageMembers']

export type RoleKey = 'owner' | 'admin' | 'member' | 'contributor' | 'viewer' | 'custom'

export interface RoleInfo {
  key: RoleKey
  label: string
  description: string
  preset: Permission[] | null
}

export const ROLES: Record<RoleKey, RoleInfo> = {
  owner: { key: 'owner', label: 'Owner', description: 'Created the book. Can do everything, including deleting it.', preset: [...PERMISSIONS] },
  admin: { key: 'admin', label: 'Admin', description: 'Everything: all entries, budgets and settings, and managing members.', preset: [...PERMISSIONS] },
  member: { key: 'member', label: 'Member', description: 'Add, edit and delete any income or expense.', preset: [...EXPENSE_PERMS, ...INCOME_PERMS] },
  contributor: { key: 'contributor', label: 'Contributor', description: 'Add income and expenses, and change only their own entries.', preset: ['addExpense', 'addIncome'] },
  viewer: { key: 'viewer', label: 'Viewer', description: 'Can see everything but change nothing.', preset: [] },
  custom: { key: 'custom', label: 'Custom', description: 'Pick exactly what they can do.', preset: null },
}

/** Roles that can be given to someone. */
export const ASSIGNABLE: RoleKey[] = ['admin', 'member', 'contributor', 'viewer']

export interface Access {
  role: RoleKey
  perms: Permission[]
}

/** Canonical order, so stored maps compare equal in security rules. */
export const canonical = (perms: Iterable<Permission>): Permission[] => {
  const set = new Set(perms)
  return PERMISSIONS.filter((p) => set.has(p))
}

const sameSet = (a: Permission[], b: Permission[]) =>
  a.length === b.length && canonical(a).every((p, i) => p === canonical(b)[i])

export const matchingRole = (perms: Permission[]): RoleKey =>
  ASSIGNABLE.find((r) => sameSet(ROLES[r].preset ?? [], perms)) ?? 'custom'

export const accessOf = (role: RoleKey): Access => ({ role, perms: canonical(ROLES[role].preset ?? []) })
export const customAccess = (perms: Iterable<Permission>): Access => {
  const list = canonical(perms)
  return { role: matchingRole(list), perms: list }
}

/** Default for invites that don't say otherwise. Must match defaultAccess() in firestore.rules. */
export const DEFAULT_ACCESS = accessOf('member')
/** Members who joined before roles existed keep full access. Must match legacyAccess() in firestore.rules. */
export const LEGACY_ACCESS = accessOf('admin')

export const accessToMap = (a: Access) => ({ role: a.role, perms: canonical(a.perms) })

export function parseAccess(raw: unknown): Access | null {
  if (!raw || typeof raw !== 'object') return null
  const m = raw as { role?: unknown; perms?: unknown }
  const perms = Array.isArray(m.perms) ? m.perms.filter((p): p is Permission => PERMISSIONS.includes(p as Permission)) : []
  const role = typeof m.role === 'string' && m.role in ROLES ? (m.role as RoleKey) : 'custom'
  return { role, perms: canonical(perms) }
}

export const hasPerm = (a: Access, p: Permission) => a.perms.includes(p)

/** Firestore map keys can't contain dots, so invite roles are keyed by the email with dots as commas. */
export const emailKey = (email: string) => email.trim().toLowerCase().replaceAll('.', ',')

export function accessSummary(a: Access): string {
  if (a.role !== 'custom') return t(ROLES[a.role].description)
  const parts: string[] = []
  const kind = (perms: Permission[], name: string, all: string) => {
    const has = perms.filter((p) => a.perms.includes(p))
    if (has.length === 3) parts.push(all)
    else if (has.length) parts.push(`${name}: ${has.map((p) => t(PERMISSION_LABEL[p]).toLowerCase()).join(', ')}`)
  }
  kind(EXPENSE_PERMS, t('expenses'), t('all expenses'))
  kind(INCOME_PERMS, t('income'), t('all income'))
  if (a.perms.includes('manageBook')) parts.push(t('book settings'))
  if (a.perms.includes('manageMembers')) parts.push(t('members'))
  return parts.length ? parts.join(' · ') : t('View only')
}
