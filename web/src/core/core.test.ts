// Same cases as the Android unit tests (SplitTest, AnalyticsTest, RolesTest).
import { describe, expect, it } from 'vitest'
import * as A from './analytics'
import { evaluate, toCsv } from './format'
import { addMonthsToDate } from './dates'
import {
  bookAccess, can, canAdd, canAddAnything, canDelete, canEdit, inviteAccess, parseBook, people,
  type Book, type SplitType, type Transaction, type TxType,
} from './models'
import { PERMISSIONS, accessOf, accessToMap, customAccess, emailKey, parseAccess, DEFAULT_ACCESS, type Access } from './roles'

const baseBook = (over: Partial<Book> = {}): Book => ({
  ...parseBook('b', {
    name: 'Home', emoji: '🏠', currency: 'BDT', ownerId: 'a', memberIds: ['a', 'b'],
    members: { a: { name: 'Ahmed' }, b: { name: 'Bina' } }, inviteCode: 'ABC123',
  }),
  ...over,
})

const tx = (amount: number, paidBy: string, o: { type?: TxType; cat?: string; day?: number; splitType?: SplitType; splits?: Record<string, number> } = {}): Transaction => ({
  id: '', type: o.type ?? 'expense', amount, title: '', categoryId: o.cat ?? 'food', note: '', paymentMethod: 'Cash',
  date: `2026-12-${String(o.day ?? 1).padStart(2, '0')}`, paidBy, createdBy: paidBy, createdByName: '', createdAtMillis: 0,
  recurringId: null, splitType: o.splitType ?? 'equal', splits: o.splits ?? {},
})

describe('splits', () => {
  const book = baseBook({ splitMode: true, guests: { guest_r: 'Rafi' } })
  const ids = people(book).map((p) => p.id)
  const nets = (...txs: Transaction[]) => Object.fromEntries(A.balances(book, txs).map((b) => [b.id, b.net]))

  it('splits equally including guests and adds up exactly', () => {
    const parts = A.shareOf(tx(100, 'a'), ids)
    expect(Object.keys(parts).sort()).toEqual(['a', 'b', 'guest_r'])
    expect(Object.values(parts).reduce((x, y) => x + y, 0)).toBeCloseTo(100, 4)
    expect(Object.values(parts).every((v) => v === 33.33 || v === 33.34)).toBe(true)
  })

  it('splits only among selected people', () => {
    const n = nets(tx(600, 'a', { splits: { a: 1, guest_r: 1 } }))
    expect(n.a).toBeCloseTo(300); expect(n.guest_r).toBeCloseTo(-300); expect(n.b).toBeCloseTo(0)
  })

  it('handles exact and shares splits', () => {
    expect(A.shareOf(tx(1000, 'b', { splitType: 'exact', splits: { a: 700, b: 300 } }), ids).a).toBeCloseTo(700)
    const s = A.shareOf(tx(3000, 'a', { splitType: 'shares', splits: { a: 2, b: 1, guest_r: 1 } }), ids)
    expect(s.a).toBeCloseTo(1500); expect(s.guest_r).toBeCloseTo(750)
  })

  it('cancels debt with settlements, which are not spending', () => {
    const dinner = tx(900, 'a')
    const back = tx(300, 'b', { type: 'settlement', splitType: 'exact', splits: { a: 300 } })
    const n = nets(dinner, back)
    expect(n.a).toBeCloseTo(300); expect(n.b).toBeCloseTo(0); expect(n.guest_r).toBeCloseTo(-300)
    expect(A.summary([dinner, back]).expense).toBeCloseTo(900)
  })

  it('settles with the fewest payments', () => {
    const txs = [tx(3000, 'a'), tx(1500, 'b'), tx(600, 'guest_r')]
    const n = nets(...txs)
    expect(Object.values(n).reduce((x, y) => x + y, 0)).toBeCloseTo(0, 1)
    const plan = A.settlementsFor(A.balances(book, txs))
    expect(plan.length).toBeLessThanOrEqual(2)
    plan.forEach((p) => { n[p.fromUid] += p.amount; n[p.toUid] -= p.amount })
    expect(Object.values(n).every((v) => Math.abs(v) < 0.01)).toBe(true)
  })
})

describe('analytics', () => {
  const book = baseBook({ monthlyBudget: 1000, categoryBudgets: { food: 300 } })

  it('summarises and tracks budgets', () => {
    const txs = [tx(400, 'a'), tx(200, 'b', { cat: 'transport' }), tx(5000, 'a', { type: 'income', cat: 'salary' })]
    expect(A.summary(txs).expense).toBeCloseTo(600)
    expect(A.summary(txs).balance).toBeCloseTo(4400)
    expect(A.budgetStatus(book, txs).ratio).toBeCloseTo(0.6)
    expect(A.categoryBudgetStatus(book, txs).find(([c]) => c.id === 'food')![1].ratio).toBeCloseTo(400 / 300)
  })

  it('settles an equal split between two members', () => {
    const plan = A.settlementsForShares(A.memberShares(book, [tx(900, 'a'), tx(100, 'b')]))
    expect(plan).toEqual([{ fromUid: 'b', toUid: 'a', amount: 400 }])
  })

  it('builds daily and monthly series', () => {
    const daily = A.dailyExpenses([tx(10, 'a', { day: 3 }), tx(5, 'b', { day: 3 })], '2026-12')
    expect(daily).toHaveLength(31); expect(daily[2]).toBeCloseTo(15)
    expect(A.monthlyTrend([], '2026-12', 6).map(([m]) => m)).toEqual(['2026-07', '2026-08', '2026-09', '2026-10', '2026-11', '2026-12'])
  })

  it('evaluates the amount calculator', () => {
    expect(evaluate('120+35')).toBeCloseTo(155)
    expect(evaluate('120+35×2')).toBeCloseTo(190)
    expect(evaluate('25/2')).toBeCloseTo(12.5)
    expect(evaluate('1,250')).toBeCloseTo(1250)
    expect(evaluate('abc')).toBeNull()
    expect(evaluate('5-10')).toBeNull()
  })

  it('adds months like java.time and exports CSV safely', () => {
    expect(addMonthsToDate('2026-01-31', 1)).toBe('2026-02-28')
    const csv = toCsv(book, [{ ...tx(10, 'a'), title: 'Tea, "special"' }])
    expect(csv.split('\n')[1]).toBe('2026-12-01,expense,"Tea, ""special""",Food & Dining,10,BDT,Cash,Ahmed,,')
  })
})

describe('roles', () => {
  const roles: Record<string, Access> = {
    admin: accessOf('admin'), member: accessOf('member'), contrib: accessOf('contributor'), viewer: accessOf('viewer'),
  }
  const book = baseBook({
    ownerId: 'owner', memberIds: ['owner', 'admin', 'member', 'contrib', 'viewer', 'legacy'], roles,
    inviteRoles: { [emailKey('new.person@gmail.com')]: accessOf('viewer') },
  })
  const t = (type: TxType, by: string) => ({ ...tx(10, by, { type }), createdBy: by })

  it('gives owner and admin everything, and legacy members full access', () => {
    PERMISSIONS.forEach((p) => { expect(can(book, 'owner', p)).toBe(true); expect(can(book, 'admin', p)).toBe(true) })
    expect(bookAccess(book, 'owner').role).toBe('owner')
    expect(can(book, 'legacy', 'manageMembers')).toBe(true)
  })

  it('lets members handle entries but not settings', () => {
    expect(canEdit(book, 'member', t('income', 'owner'))).toBe(true)
    expect(canDelete(book, 'member', t('expense', 'owner'))).toBe(true)
    expect(can(book, 'member', 'manageBook')).toBe(false)
  })

  it('lets contributors change only their own entries', () => {
    expect(canEdit(book, 'contrib', t('expense', 'contrib'))).toBe(true)
    expect(canDelete(book, 'contrib', t('income', 'contrib'))).toBe(true)
    expect(canEdit(book, 'contrib', t('expense', 'owner'))).toBe(false)
  })

  it('stops viewers, and treats settlements as expenses', () => {
    expect(canAddAnything(book, 'viewer')).toBe(false)
    const incomeOnly = baseBook({ roles: { b: customAccess(['addIncome']) } })
    expect(canAdd(incomeOnly, 'b', 'settlement')).toBe(false)
    expect(canAdd(incomeOnly, 'b', 'income')).toBe(true)
    expect(incomeOnly.roles.b.role).toBe('custom')
  })

  it('stores permissions in a stable order that matches Android', () => {
    const a = customAccess(['manageBook', 'addIncome', 'addExpense'])
    expect(accessToMap(a)).toEqual({ role: 'custom', perms: ['addExpense', 'addIncome', 'manageBook'] })
    expect(parseAccess(accessToMap(a))).toEqual(a)
    expect(inviteAccess(book, 'New.Person@gmail.com').role).toBe('viewer')
    expect(inviteAccess(book, 'someone@else.com')).toEqual(DEFAULT_ACCESS)
  })
})
