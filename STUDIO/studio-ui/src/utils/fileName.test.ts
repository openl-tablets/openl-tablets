import { describe, expect, it } from 'vitest'
import { isValidFileName, isValidFilePath } from './fileName'

describe('isValidFileName', () => {
    it.each(['Rates.xlsx', 'rules.xml', 'a b.txt', 'v1.2'])('takes %j', name => {
        expect(isValidFileName(name)).toBe(true)
    })

    it.each([
        'a\\b',
        'a/b',
        'a:b',
        'a;b',
        'a<b',
        'a>b',
        'a?b',
        'a*b',
        'a%b',
        "a'b",
        'a[b',
        'a]b',
        'a|b',
        'a"b',
        ' a',
        'a ',
        'a.'
    ])('refuses %j', name => {
        expect(isValidFileName(name)).toBe(false)
    })
})

describe('isValidFilePath', () => {
    it.each(['rules', 'rules/2026', 'a b/c.d'])('takes %j', path => {
        expect(isValidFilePath(path)).toBe(true)
    })

    it.each(['rules/a:b', 'rules /2026', 'rules./2026', 'rules//2026', ''])('refuses %j', path => {
        expect(isValidFilePath(path)).toBe(false)
    })
})
