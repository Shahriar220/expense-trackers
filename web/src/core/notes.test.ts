// Same cases as the Android NotesTest where they overlap (plain text, markers).
import { describe, expect, it } from 'vitest'
import { blocksToMd, htmlToNotes, notesToHtml, parseInline, parseNotes, plainNotes, type NodeLike } from './notes'

const T = (text: string): NodeLike => ({ nodeType: 3, nodeName: '#text', textContent: text, childNodes: [] })
const E = (tag: string, ...kids: (NodeLike | string)[]): NodeLike => ({
  nodeType: 1, nodeName: tag.toUpperCase(), textContent: null,
  childNodes: kids.map((k) => (typeof k === 'string' ? T(k) : k)),
})
const root = (...kids: (NodeLike | string)[]) => E('div', ...kids)

describe('notes markdown', () => {
  it('reads bold, italic and strikethrough', () => {
    expect(parseInline('a **b** *c* ~~d~~ ***e***')).toEqual([
      { text: 'a ', bold: false, italic: false, strike: false },
      { text: 'b', bold: true, italic: false, strike: false },
      { text: ' ', bold: false, italic: false, strike: false },
      { text: 'c', bold: false, italic: true, strike: false },
      { text: ' ', bold: false, italic: false, strike: false },
      { text: 'd', bold: false, italic: false, strike: true },
      { text: ' ', bold: false, italic: false, strike: false },
      { text: 'e', bold: true, italic: true, strike: false },
    ])
  })
  it('leaves lone markers and escapes as text', () => {
    expect(plainNotes('5 * 3 = 15')).toBe('5 * 3 = 15')
    expect(plainNotes('a \\*b\\* \\\\ c')).toBe('a *b* \\ c')
  })
  it('groups list lines', () => {
    expect(parseNotes('Buy:\n- milk\n- eggs\n1. first\n2. second\nend').map((b) => b.kind)).toEqual(['p', 'ul', 'ol', 'p'])
    expect(plainNotes('Buy:\n- milk\n- **eggs**\n\n1. call')).toBe('Buy: • milk • eggs 1. call')
  })
  it('round-trips through blocks', () => {
    const md = 'Hello **bold** and *it* ~~gone~~\n\n- one\n- *two*\n1. a\n2. b\n\\- not a list\n3\\. not numbered\nstar \\* and tilde \\~'
    expect(blocksToMd(parseNotes(md))).toBe(md)
  })
  it('escapes HTML when building the editor', () => {
    expect(notesToHtml('<img src=x onerror=alert(1)> **b**')).toBe('<div>&lt;img src=x onerror=alert(1)&gt; <b>b</b></div>')
    expect(notesToHtml('- a\n\nx')).toBe('<ul><li>a</li></ul><div><br></div><div>x</div>')
  })
})

describe('reading the editor', () => {
  it('turns browser markup into markdown', () => {
    const dom = root('First ', E('b', 'bold'), ' and ', E('i', 'it'),
      E('div', E('br')),
      E('div', E('strike', 'old'), ' text'),
      E('ul', E('li', 'milk'), E('li', E('b', 'eggs'))),
      E('ol', E('li', 'one'), E('li', 'two', E('ul', E('li', 'nested')))),
      E('div', '- looks like a list'))
    expect(htmlToNotes(dom)).toBe('First **bold** and *it*\n\n~~old~~ text\n- milk\n- **eggs**\n1. one\n2. two\n3. nested\n\\- looks like a list')
  })
  it('keeps spaces outside markers and splits on <br>', () => {
    expect(htmlToNotes(root(E('b', 'bold '), 'x', E('br'), 'y'))).toBe('**bold** x\ny')
  })
  it('escapes typed markers and drops trailing empty lines', () => {
    expect(htmlToNotes(root('2 * 3 ~ 4', E('div', E('br')), E('div', E('br'))))).toBe('2 \\* 3 \\~ 4')
    expect(plainNotes(htmlToNotes(root('2 * 3')))).toBe('2 * 3')
  })
  it('round-trips the editor’s own markup', () => {
    const md = 'Plan **this** *week*\n- ~~done~~\n- next'
    // Feed notesToHtml's output back in through a tiny HTML reader made of the same fake nodes.
    const dom = root(E('div', 'Plan ', E('b', 'this'), ' ', E('i', 'week')), E('ul', E('li', E('s', 'done')), E('li', 'next')))
    expect(notesToHtml(md)).toBe('<div>Plan <b>this</b> <i>week</i></div><ul><li><s>done</s></li><li>next</li></ul>')
    expect(htmlToNotes(dom)).toBe(md)
  })
})
