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

const as = (uid: string, email = `${uid}@x.com`): Firestore => env.authenticatedContext(uid, { email }).firestore() as unknown as Firestore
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
