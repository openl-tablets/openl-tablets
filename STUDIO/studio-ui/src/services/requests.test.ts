import { jsonRequest, mergePatch } from './requests'

describe('requests', () => {
    it('sends a value as JSON with the method asked for', () => {
        expect(jsonRequest('PUT', { name: 'Auto', tags: ['a'] })).toEqual({
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: '{"name":"Auto","tags":["a"]}',
        })
    })

    it('patches a resource with a JSON Merge Patch', () => {
        expect(mergePatch({ url: null })).toEqual({
            method: 'PATCH',
            headers: { 'Content-Type': 'application/merge-patch+json' },
            body: '{"url":null}',
        })
    })
})
