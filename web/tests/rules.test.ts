// Security rules tests: run against the Firestore emulator with the real firestore.rules.
//   npm run ci:rules   (starts the emulator, runs these, stops it)
import { assertFails, assertSucceeds, initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import {
  Timestamp, arrayRemove, arrayUnion, deleteDoc, deleteField, doc, getDoc, setDoc, updateDoc, type Firestore,
} from 'firebase/firestore'
import { afterAll, beforeAll, beforeEach, describe, it } from 'vitest'

const ALL = ['addExpense', 'editExpense', 'deleteExpense', 'addIncome', 'editIncome', 'deleteIncome', 'manageBook', 'manageMembers']
const MEMBER = { role: 'member', perms: ALL.slice(0, 6) }
const ADMIN = { role: 'admin', perms: ALL }
const CONTRIB = { role: 'contributor', perms: ['addExpense', 'addIncome'] }
const VIEWER = { role: 'viewer', perms: [] as string[] }

let env: RulesTestEnvironment

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-expense',
    firestore: { rules: readFileSync(resolve(__dirname, '../../firestore.rules'), 'utf8'), host: '127.0.0.1', port: 8080 },
  })
})
afterAll(() => env.cleanup())

const as = (uid: string, email = `${uid}@x.com`, confirmed = true): Firestore =>
  env.authenticatedContext(uid, { email, email_verified: confirmed }).firestore() as unknown as Firestore
const book = (db: Firestore) => doc(db, 'books', 'b1')
const tx = (db: Firestore, id = 't1') => doc(db, 'books', 'b1', 'transactions', id)
const txData = (by: string, type = 'expense', amount = 100) => ({
  type, amount, title: 'Tea', note: '', categoryId: 'food', paymentMethod: 'Cash', date: Timestamp.now(),
  paidBy: by, createdBy: by, createdByName: by, splitType: 'equal', splits: {},
})

beforeEach(async () => {
  await env.clearFirestore()
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore() as unknown as Firestore
    await setDoc(book(db), {
      name: 'Home', ownerId: 'owner', memberIds: ['owner', 'admin', 'member', 'contrib', 'viewer', 'legacy'],
      members: Object.fromEntries(['owner', 'admin', 'member', 'contrib', 'viewer', 'legacy'].map((u) => [u, { name: u }])),
      roles: { admin: ADMIN, member: MEMBER, contrib: CONTRIB, viewer: VIEWER },
      invitedEmails: ['new@x.com'], inviteRoles: { 'new@x,com': VIEWER }, inviteCode: 'CODE12', codeAccess: CONTRIB,
      monthlyBudget: 0, guests: {},
    })
    await setDoc(doc(db, 'inviteCodes', 'CODE12'), { bookId: 'b1', createdBy: 'owner', access: CONTRIB })
    await setDoc(tx(db, 'byOwner'), txData('owner'))
    await setDoc(tx(db, 'byContrib'), txData('contrib'))
    await setDoc(tx(db, 'incomeByOwner'), txData('owner', 'income'))
  })
})

describe('transactions', () => {
  it('lets everyone in the book read, outsiders not', async () => {
    await assertSucceeds(getDoc(tx(as('viewer'), 'byOwner')))
    await assertFails(getDoc(tx(as('stranger'), 'byOwner')))
  })

  it('checks add permission per kind', async () => {
    await assertSucceeds(setDoc(tx(as('contrib'), 'n1'), txData('contrib')))
    await assertSucceeds(setDoc(tx(as('member'), 'n2'), txData('member', 'income')))
    await assertFails(setDoc(tx(as('viewer'), 'n3'), txData('viewer')))
    await assertFails(setDoc(tx(as('viewer'), 'n4'), txData('viewer', 'settlement')))
  })

  it('lets contributors change only their own entries', async () => {
    await assertSucceeds(updateDoc(tx(as('contrib'), 'byContrib'), { amount: 50 }))
    await assertFails(updateDoc(tx(as('contrib'), 'byOwner'), { amount: 50 }))
    await assertFails(deleteDoc(tx(as('contrib'), 'byOwner')))
    await assertSucceeds(deleteDoc(tx(as('contrib'), 'byContrib')))
  })

  it('lets members and legacy members change anyone’s entries', async () => {
    await assertSucceeds(updateDoc(tx(as('member'), 'byOwner'), { amount: 70 }))
    await assertSucceeds(deleteDoc(tx(as('member'), 'incomeByOwner')))
    await assertSucceeds(deleteDoc(tx(as('legacy'), 'byOwner')))
  })

  it('stops viewers changing anything', async () => {
    await assertFails(updateDoc(tx(as('viewer'), 'byOwner'), { amount: 1 }))
    await assertFails(deleteDoc(tx(as('viewer'), 'byOwner')))
  })

  it('rejects invalid amounts', async () => {
    await assertFails(setDoc(tx(as('owner'), 'bad'), txData('owner', 'expense', -5)))
  })
})

describe('tasks', () => {
  const task = (db: Firestore, id = 'k1') => doc(db, 'books', 'b1', 'tasks', id)
  const taskData = (by: string, extra: Record<string, unknown> = {}) => ({
    title: 'Fix the tap', notes: '', status: 'todo', priority: 'medium', dueDate: Timestamp.now(),
    assignee: null, createdBy: by, createdByName: by, completedAt: null, ...extra,
  })
  beforeEach(async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore() as unknown as Firestore
      await setDoc(task(db, 'byOwner'), taskData('owner', { assignee: 'viewer' }))
      await setDoc(task(db, 'byContrib'), taskData('contrib'))
    })
  })

  it('lets members read, outsiders not', async () => {
    await assertSucceeds(getDoc(task(as('viewer'), 'byOwner')))
    await assertFails(getDoc(task(as('stranger'), 'byOwner')))
  })

  it('lets everyone but viewers add tasks, only as themselves', async () => {
    await assertSucceeds(setDoc(task(as('contrib'), 'n1'), taskData('contrib')))
    await assertFails(setDoc(task(as('viewer'), 'n2'), taskData('viewer')))
    await assertFails(setDoc(task(as('contrib'), 'n3'), taskData('owner')))
    await assertFails(setDoc(task(as('stranger'), 'n4'), taskData('stranger')))
  })

  it('checks the fields', async () => {
    await assertFails(setDoc(task(as('owner'), 'b1'), taskData('owner', { title: '' })))
    await assertFails(setDoc(task(as('owner'), 'b2'), taskData('owner', { status: 'blocked' })))
    await assertFails(setDoc(task(as('owner'), 'b3'), taskData('owner', { priority: 'urgent' })))
    await assertFails(setDoc(task(as('owner'), 'b4'), taskData('owner', { dueDate: 'tomorrow' })))
    await assertSucceeds(setDoc(task(as('owner'), 'ok'), taskData('owner', { dueDate: null })))
    await assertSucceeds(setDoc(task(as('owner'), 't1'), taskData('owner', { minutesSpent: 90 })))
    await assertSucceeds(setDoc(task(as('owner'), 't2'), taskData('owner', { minutesSpent: null })))
    await assertFails(setDoc(task(as('owner'), 't3'), taskData('owner', { minutesSpent: 1.5 })))
    await assertFails(setDoc(task(as('owner'), 't4'), taskData('owner', { minutesSpent: 0 })))
    await assertFails(setDoc(task(as('owner'), 't5'), taskData('owner', { minutesSpent: 60001 })))
    await assertFails(setDoc(task(as('owner'), 't6'), taskData('owner', { minutesSpent: '1h' })))
  })

  it('lets writers edit any task but never change its author', async () => {
    await assertSucceeds(updateDoc(task(as('contrib'), 'byOwner'), { title: 'Fix both taps' }))
    await assertFails(updateDoc(task(as('member'), 'byOwner'), { createdBy: 'member' }))
  })

  it('lets a viewer move only their own task along, and nothing else', async () => {
    await assertSucceeds(updateDoc(task(as('viewer'), 'byOwner'), { status: 'done', completedAt: Timestamp.now() }))
    await assertFails(updateDoc(task(as('viewer'), 'byOwner'), { title: 'Mine now' }))
    await assertFails(updateDoc(task(as('viewer'), 'byContrib'), { status: 'done' }))
  })

  it('lets authors and managers delete', async () => {
    await assertFails(deleteDoc(task(as('contrib'), 'byOwner')))
    await assertFails(deleteDoc(task(as('member'), 'byContrib')))
    await assertSucceeds(deleteDoc(task(as('contrib'), 'byContrib')))
    await assertSucceeds(deleteDoc(task(as('admin'), 'byOwner')))
  })
})

describe('book settings and members', () => {
  it('needs manageBook for settings, but anyone may rename themselves', async () => {
    await assertFails(updateDoc(book(as('member')), { monthlyBudget: 500 }))
    await assertSucceeds(updateDoc(book(as('admin')), { monthlyBudget: 500 }))
    await assertSucceeds(updateDoc(book(as('viewer')), { 'members.viewer.name': 'Vee' }))
    await assertFails(updateDoc(book(as('viewer')), { 'members.member.name': 'Hacked' }))
  })

  it('needs manageMembers to change roles, and nobody can promote themselves', async () => {
    await assertFails(updateDoc(book(as('member')), { 'roles.member': ADMIN }))
    await assertFails(updateDoc(book(as('member')), { 'roles.viewer': MEMBER }))
    await assertSucceeds(updateDoc(book(as('admin')), { 'roles.viewer': MEMBER }))
    await assertSucceeds(updateDoc(book(as('owner')), { 'roles.member': VIEWER }))
  })

  it('lets admins remove members but never the owner', async () => {
    await assertSucceeds(updateDoc(book(as('admin')), { memberIds: arrayRemove('viewer'), 'members.viewer': deleteField(), 'roles.viewer': deleteField() }))
    await assertFails(updateDoc(book(as('admin')), { memberIds: arrayRemove('owner') }))
    await assertFails(updateDoc(book(as('member')), { memberIds: arrayRemove('contrib') }))
  })

  it('lets anyone but the owner leave', async () => {
    await assertSucceeds(updateDoc(book(as('viewer')), { memberIds: arrayRemove('viewer'), 'members.viewer': deleteField(), 'roles.viewer': deleteField() }))
    await assertFails(updateDoc(book(as('owner')), { memberIds: arrayRemove('owner') }))
  })

  it('lets only the owner delete the book', async () => {
    await assertFails(deleteDoc(book(as('admin'))))
    await assertSucceeds(deleteDoc(book(as('owner'))))
  })
})

describe('joining', () => {
  const join = (uid: string, email: string, role: object, extra: object = {}) =>
    updateDoc(book(as(uid, email)), { memberIds: arrayUnion(uid), [`members.${uid}`]: { name: uid }, [`roles.${uid}`]: role, ...extra })

  it('accepts an email invite only with the role offered', async () => {
    await assertFails(join('new', 'new@x.com', ADMIN, { invitedEmails: arrayRemove('new@x.com') }))
    await assertSucceeds(join('new', 'new@x.com', VIEWER, { invitedEmails: arrayRemove('new@x.com') }))
  })

  it('ignores an email invite until the address is confirmed', async () => {
    const invite = { memberIds: arrayUnion('new'), 'members.new': { name: 'new' }, 'roles.new': VIEWER, invitedEmails: arrayRemove('new@x.com') }
    await assertFails(getDoc(book(as('new', 'new@x.com', false))))
    await assertFails(updateDoc(book(as('new', 'new@x.com', false)), invite))
    await assertFails(updateDoc(book(as('new', 'new@x.com', false)), { invitedEmails: arrayRemove('new@x.com') }))
    await assertSucceeds(getDoc(book(as('new', 'new@x.com'))))
  })

  it('still lets an unconfirmed address join with the code, and members keep access', async () => {
    const byCode = { memberIds: arrayUnion('new'), 'members.new': { name: 'new' }, 'roles.new': CONTRIB, lastJoin: { uid: 'new', code: 'CODE12' } }
    await assertSucceeds(updateDoc(book(as('new', 'new@x.com', false)), byCode))
    await assertSucceeds(getDoc(tx(as('member', 'member@x.com', false), 'byOwner')))
    await assertSucceeds(setDoc(tx(as('member', 'member@x.com', false), 'n9'), txData('member')))
  })

  it('joins with the code only with the code’s role', async () => {
    const lastJoin = { lastJoin: { uid: 'pal', code: 'CODE12' } }
    await assertFails(join('pal', 'pal@x.com', ADMIN, lastJoin))
    await assertSucceeds(join('pal', 'pal@x.com', CONTRIB, lastJoin))
  })

  it('rejects a wrong code or no invite', async () => {
    await assertFails(join('pal', 'pal@x.com', CONTRIB, { lastJoin: { uid: 'pal', code: 'WRONG1' } }))
    await assertFails(join('pal', 'pal@x.com', CONTRIB))
  })

  it('lets only managers create or change invite codes', async () => {
    await assertFails(updateDoc(doc(as('member'), 'inviteCodes', 'CODE12'), { access: ADMIN }))
    await assertSucceeds(updateDoc(doc(as('admin'), 'inviteCodes', 'CODE12'), { access: MEMBER }))
  })
})
