import type React from 'react'

/**
 * Keyboard handler that runs the same action as a click when Enter or Space is pressed. Lets a
 * non-native interactive element (a clickable table row, or a tree row given `role="treeitem"`, with
 * `tabIndex={0}`) be operated from the keyboard, matching the behavior of a real button.
 *
 * A held key repeats, which would run the action over and over: it is pressed once, so it acts once.
 */
export const onActivate =
    (action: () => void) =>
        (e: React.KeyboardEvent): void => {
            if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault()
                if (!e.repeat) {
                    action()
                }
            }
        }

/** What makes a chip or a text a button: it is pressed by a click, and from the keyboard by Enter or Space. */
export const pressable = (action: () => void) => ({ role: 'button', tabIndex: 0, onClick: action, onKeyDown: onActivate(action) })

/**
 * {@link onActivate} for a row that holds controls of its own: only a key pressed while the row itself has the focus
 * picks it. A key pressed on a control inside the row, or in a menu the control opens, is the control's own.
 */
export const onRowActivate = (action: () => void) => {
    const activate = onActivate(action)
    return (event: React.KeyboardEvent): void => {
        if (event.target === event.currentTarget) {
            activate(event)
        }
    }
}
