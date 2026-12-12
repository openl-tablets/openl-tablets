import type React from 'react'
import { onActivate, onRowActivate } from 'utils/keyboardActivate'

const keyEvent = (key: string, repeat = false): React.KeyboardEvent => {
    const preventDefault = vi.fn()
    return { key, repeat, preventDefault } as unknown as React.KeyboardEvent
        & { preventDefault: ReturnType<typeof vi.fn> }
}

describe('onActivate', () => {
    it('runs the action and prevents the default on Enter', () => {
        const action = vi.fn()
        const event = keyEvent('Enter')

        onActivate(action)(event)

        expect(action).toHaveBeenCalledTimes(1)
        expect(event.preventDefault).toHaveBeenCalledTimes(1)
    })

    it('runs the action and prevents the default on Space', () => {
        const action = vi.fn()
        const event = keyEvent(' ')

        onActivate(action)(event)

        expect(action).toHaveBeenCalledTimes(1)
        expect(event.preventDefault).toHaveBeenCalledTimes(1)
    })

    it('acts once on a held key, which repeats while it is down', () => {
        const action = vi.fn()
        const handler = onActivate(action)

        handler(keyEvent('Enter'))
        handler(keyEvent('Enter', true))
        handler(keyEvent('Enter', true))

        expect(action).toHaveBeenCalledTimes(1)
    })

    it('ignores other keys — no action, no preventDefault', () => {
        const action = vi.fn()
        const tab = keyEvent('Tab')
        const arrow = keyEvent('ArrowDown')
        const letter = keyEvent('a')

        const handler = onActivate(action)
        handler(tab)
        handler(arrow)
        handler(letter)

        expect(action).not.toHaveBeenCalled()
        expect(tab.preventDefault).not.toHaveBeenCalled()
        expect(arrow.preventDefault).not.toHaveBeenCalled()
        expect(letter.preventDefault).not.toHaveBeenCalled()
    })
})

describe('onRowActivate', () => {
    const row = {}
    const pressed = (key: string, target: object) => {
        const event = keyEvent(key) as React.KeyboardEvent & { preventDefault: ReturnType<typeof vi.fn> }
        return Object.assign(event, { target, currentTarget: row })
    }

    it('picks the row on Enter or Space pressed on the row itself', () => {
        const action = vi.fn()
        const handler = onRowActivate(action)

        handler(pressed('Enter', row))
        handler(pressed(' ', row))

        expect(action).toHaveBeenCalledTimes(2)
    })

    it('leaves a key pressed on a control inside the row to the control', () => {
        const action = vi.fn()
        const event = pressed('Enter', {})

        onRowActivate(action)(event)

        expect(action).not.toHaveBeenCalled()
        // Not prevented, so the control is pressed as the browser presses it.
        expect(event.preventDefault).not.toHaveBeenCalled()
    })
})
