import { describe, expect, it } from 'vitest'
import { pageOf, withPage } from './pageParams'
import { DEFAULT_PAGE_SIZE } from '../constants/ui'

describe('withPage', () => {
    it('writes the page and the size beside the other parameters', () => {
        const next = withPage(new URLSearchParams('q=rating'), 3, 50)

        expect(next.toString()).toBe('q=rating&page=3&size=50')
    })

    it('leaves the first page and the default size out of the address', () => {
        const next = withPage(new URLSearchParams('q=rating&page=3&size=50'), 1, 25)

        expect(next.toString()).toBe('q=rating')
    })

    it('does not change the parameters it was given', () => {
        const params = new URLSearchParams('page=2')

        withPage(params, 4, 100)

        expect(params.toString()).toBe('page=2')
    })
})

describe('pageOf', () => {
    it('reads the page and the size the address names', () => {
        expect(pageOf(new URLSearchParams('page=3&size=50'))).toEqual({ page: 3, pageSize: 50 })
    })

    it.each(['', 'page=0&size=-5', 'page=1.5&size=12.5', 'page=two&size=many'])(
        'reads the first page and the default size from "%s"',
        query => expect(pageOf(new URLSearchParams(query))).toEqual({ page: 1, pageSize: DEFAULT_PAGE_SIZE })
    )
})
