// The draft cases of the Android assistant's own test set, plus the word resolvers from AssistantTest.
import { describe, expect, it } from 'vitest'
import evalSet from '../../../app/src/test/resources/assistant-eval.json?raw'
import { parseBook } from './models'
import * as Q from './quickEntry'

const today = '2026-12-12' // a Saturday
const home = parseBook('home', {
  name: 'Home', currency: 'BDT', ownerId: 'a', memberIds: ['a', 'b'], members: { a: { name: 'Ahmed' }, b: { name: 'Bina' } },
})
const trip = { ...home, id: 'trip', splitMode: true, guests: { g_rahim: 'Rahim' } }

const { cases } = JSON.parse(evalSet) as { cases: { book: string; q: string; draft?: Partial<Q.DraftEntry> }[] }

describe('quick entry', () => {
  it.each(cases.filter((c) => c.draft))('drafts “$q”', ({ book, q, draft }) => {
    expect(Q.parseEntry(q, book === 'trip' ? trip : home, 'a', today)).toMatchObject(draft!)
  })

  it('reads sentences the way speech recognition writes them', () => {
    expect(Q.parseEntry('I spent 350 taka on lunch yesterday.', home, 'a', today))
      .toEqual({ type: 'expense', amount: 350, title: 'Lunch', categoryId: 'food', paymentMethod: 'Cash', date: '2026-12-11', paidBy: null })
    expect(Q.parseEntry('Paid ৳1,250 for groceries with bKash', home, 'a', today))
      .toMatchObject({ amount: 1250, title: 'Groceries', categoryId: 'groceries', paymentMethod: 'Mobile banking' })
    expect(Q.parseEntry('Coffee $4.50', home, 'a', today)).toMatchObject({ amount: 4.5, categoryId: 'food' })
  })

  it('keeps Bangla words whole', () => {
    expect(Q.parseEntry('রিকশা ভাড়া ৫০ টাকা', home, 'a', today)).toMatchObject({ amount: 50, title: 'রিকশা ভাড়া' })
  })

  it('ignores questions and text without an amount', () => {
    expect(Q.parseEntry('did I spend more than 5000?', home, 'a', today)).toBeNull()
    expect(Q.parseEntry('lunch with Bina', home, 'a', today)).toBeNull()
  })
})

describe('resolvers', () => {
  it('reads dates, never in the future', () => {
    expect(Q.date('on monday', today)).toBe('2026-12-07')
    expect(Q.date('last saturday', today)).toBe('2026-12-05')
    expect(Q.date('5 dec', today)).toBe('2026-12-05')
    expect(Q.date('december 5th', today)).toBe('2026-12-05')
    expect(Q.date('20 dec', today)).toBe('2025-12-20')
    expect(Q.date('5/12', today)).toBe('2026-12-05')
    expect(Q.date('2026-01-03', today)).toBe('2026-01-03')
    expect(Q.date('31 june', today)).toBeNull()
  })

  it('reads months', () => {
    expect(Q.month('last month', today)).toBe('2026-11')
    expect(Q.month('November', today)).toBe('2026-11')
    expect(Q.month('dec 2025', today)).toBe('2025-12')
    expect(Q.month('november', '2026-03-01')).toBe('2025-11')
    expect(Q.month('last 6 months', today)).toBeNull()
  })

  it('reads amounts', () => {
    expect(Q.amount('dinner 1.5k')).toBe(1500)
    expect(Q.amount('2 lakh')).toBe(200000)
    expect(Q.amount('৩৫০ টাকা')).toBe(350)
    expect(Q.amount('৩৫০টাকা')).toBe(350)
    expect(Q.amount('fuel 1200tk')).toBe(1200)
    expect(Q.amount('5kg rice 300')).toBe(300)
    expect(Q.amount('on 5 dec movie 800')).toBe(800)
    expect(Q.amount('nothing')).toBeNull()
  })

  it('reads payment methods and people', () => {
    expect(Q.paymentMethod('paid with bKash')).toBe('Mobile banking')
    expect(Q.paymentMethod('nothing')).toBeNull()
    expect(Q.person(trip, 'rahim', 'a')).toBe('g_rahim')
    expect(Q.person(trip, 'me', 'a')).toBe('a')
    expect(Q.person(trip, 'zed', 'a')).toBeNull()
  })
})
