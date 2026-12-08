/**
 * A column that fills what is left of its parent and shrinks with it instead of stretching it: what it holds scrolls
 * or is clipped inside it.
 */
export const fillColumn = `
    flex: 1;
    min-width: 0;
    min-height: 0;
    display: flex;
    flex-direction: column;
`
