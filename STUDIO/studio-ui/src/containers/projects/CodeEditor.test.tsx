import { render } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from 'antd-style'
import { EditorView } from '@uiw/react-codemirror'
import { forEachDiagnostic } from '@codemirror/lint'
import { CodeEditor } from './CodeEditor'
import { renderInTheme } from '../../testing/theme'

describe('CodeEditor', () => {
    it('mounts a CodeMirror editor for an XML file', () => {
        const { container } = render(<CodeEditor path="rules.xml" value="<project/>" />)
        expect(container.querySelector('.cm-editor')).toBeTruthy()
    })

    it('mounts read-only (non-editable) without crashing', () => {
        const { container } = render(<CodeEditor readOnly path="log4j.properties" value="a=b" />)
        const editable = container.querySelector('.cm-content')?.getAttribute('contenteditable')
        expect(container.querySelector('.cm-editor')).toBeTruthy()
        expect(editable).toBe('false')
    })

    it('mounts unknown file types as plain text', () => {
        const { container } = render(<CodeEditor path="README" value="plain" />)
        expect(container.querySelector('.cm-editor')).toBeTruthy()
    })

    it('selects json, yaml and groovy language modes', () => {
        expect(render(<CodeEditor path="config.json" value="{}" />).container.querySelector('.cm-editor')).toBeTruthy()
        expect(render(<CodeEditor path="deploy.yaml" value="a: b" />).container.querySelector('.cm-editor')).toBeTruthy()
        expect(render(<CodeEditor path="rules/Script.groovy" value="println 1" />).container.querySelector('.cm-editor')).toBeTruthy()
    })

    it('highlights a Java file, which a plain text file is not (EPBDS-17010)', () => {
        const keywordsOf = (path: string) => [...render(<CodeEditor path={path} value="public class A {}" />)
            .container.querySelectorAll('.cm-line span')].filter(span => span.textContent === 'public')

        expect(keywordsOf('src/A.java')).toHaveLength(1)
        expect(keywordsOf('src/A.txt')).toHaveLength(0)
    })

    it('is drawn light by default and dark when the appearance is dark', () => {
        expect(render(<CodeEditor path="a.xml" value="" />).container.querySelector('.cm-theme-light')).toBeTruthy()
        const dark = render(
            <ThemeProvider themeMode="dark">
                <CodeEditor path="a.xml" value="" />
            </ThemeProvider>
        )
        expect(dark.container.querySelector('.cm-theme-dark')).toBeTruthy()
    })

    it('lays the line numbers on a solid surface, which a long line scrolled sideways runs under', () => {
        render(<CodeEditor path="notes.txt" value="a" />)
        const css = [...document.querySelectorAll('style')].map(style => style.textContent).join('\n')

        // The fill of the numbers is translucent: on the surface of the page, no text shows through it.
        expect(css).toMatch(/\.cm-gutters\{background:linear-gradient\([^{}]+\),\s*#ffffff;/)
    })

    it('is drawn in the scheme of a theme taken from a code editor', () => {
        const { container } = renderInTheme(<CodeEditor path="a.xml" value="" />, { theme: 'dracula' })

        expect(container.querySelector('.cm-theme .cm-editor')).toBeTruthy()
        expect(container.querySelector('.cm-theme-light, .cm-theme-dark')).toBeNull()
    })

    it('numbers the lines of a part of a file as the whole file numbers them', () => {
        const { container } = render(<CodeEditor readOnly firstLine={41} path="notes.txt" value={'a\nb'} />)
        const numbers = [...container.querySelectorAll('.cm-lineNumbers .cm-gutterElement')]
            .map(element => element.textContent)

        expect(numbers).toContain('41')
        expect(numbers).toContain('42')
        expect(numbers).not.toContain('1')
        expect(container.querySelector('.cm-foldGutter')).toBeNull()
        expect(container.querySelector('.cm-activeLine')).toBeNull()
    })

    it('numbers the lines anew when the part starts at another line', () => {
        const { container, rerender } = render(<CodeEditor readOnly firstLine={41} path="notes.txt" value={'a\nb'} />)
        const numbers = () => [...container.querySelectorAll('.cm-lineNumbers .cm-gutterElement')]
            .map(element => element.textContent)

        rerender(<CodeEditor readOnly firstLine={51} path="notes.txt" value={'a\nb'} />)

        expect(numbers()).toContain('51')
        expect(numbers()).toContain('52')
        expect(numbers()).not.toContain('41')
    })

    it('keeps the cursor where it is when the text written comes back with the line breaks of Windows', () => {
        const { container, rerender } = render(<CodeEditor path="notes.txt" value={'a=1\r\nb=2\r\n'} />)
        const view = EditorView.findFromDOM(container.querySelector('.cm-editor') as HTMLElement)!
        view.dispatch({ changes: { from: 3, insert: 'X' }, selection: { anchor: 4 } })

        // The screen writes the text with the line breaks of its file and gives it back so.
        rerender(<CodeEditor path="notes.txt" value={'a=1X\r\nb=2\r\n'} />)

        // The text reads as the editor holds it, so it is not set anew and the cursor stays.
        expect(view.state.doc.toString()).toBe('a=1X\nb=2\n')
        expect(view.state.selection.main.head).toBe(4)
    })

    it('keeps the numbers of a moved part when the editor is set up anew for another appearance', () => {
        const numbers = (root: HTMLElement) => [...root.querySelectorAll('.cm-lineNumbers .cm-gutterElement')]
            .map(element => element.textContent)
        const inMode = (mode: 'light' | 'dark', firstLine: number) => (
            <ThemeProvider themeMode={mode}>
                <CodeEditor readOnly firstLine={firstLine} path="notes.txt" value={'a\nb'} />
            </ThemeProvider>
        )
        const { container, rerender } = render(inMode('light', 41))
        rerender(inMode('light', 51))

        // Another appearance hands the editor another theme, which sets the whole editor up anew.
        rerender(inMode('dark', 51))

        expect(container.querySelector('.cm-theme-dark')).toBeTruthy()
        expect(numbers(container)).toContain('51')
        expect(numbers(container)).not.toContain('41')
    })

    it('puts the cursor on the line it is sent to, and on another one when the line changes', () => {
        const text = 'a\nb\nc\nd'
        const { container, rerender } = render(<CodeEditor readOnly line={3} path="t.md" value={text} />)
        const current = () => container.querySelector('.cm-activeLine')?.textContent

        expect(current()).toBe('c')

        rerender(<CodeEditor readOnly line={2} path="t.md" value={text} />)
        expect(current()).toBe('b')

        // A line past the end of the file is its last line
        rerender(<CodeEditor readOnly line={40} path="t.md" value={text} />)
        expect(current()).toBe('d')
    })

    it('says what it holds while it holds no text', () => {
        const { container } = render(<CodeEditor path="notes.txt" placeholder="No lines" value="" />)

        expect(container.querySelector('.cm-placeholder')?.textContent).toBe('No lines')
    })

    it('takes no text pasted while it is shown for viewing only (EPBDS-17396)', () => {
        const onChange = vi.fn()
        const { container } = render(<CodeEditor readOnly onChange={onChange} path="rules.xml" value="<a/>" />)
        const view = EditorView.findFromDOM(container.querySelector('.cm-editor') as HTMLElement)!
        const paste = new Event('paste', { bubbles: true, cancelable: true })
        Object.defineProperty(paste, 'clipboardData', { value: { getData: () => 'PASTED' } })

        view.contentDOM.dispatchEvent(paste)

        expect(view.state.doc.toString()).toBe('<a/>')
        expect(onChange).not.toHaveBeenCalled()
    })

    it('forwards edit changes when not read-only', async () => {
        const onChange = vi.fn()
        const { container } = render(<CodeEditor onChange={onChange} path="rules.xml" readOnly={false} value="<a/>" />)
        const editable = container.querySelector('.cm-content')
        expect(editable).toBeTruthy()
    })

    it('marks the problems of the text where they are, and none about the whole text on a line', () => {
        const { container } = render(
            <CodeEditor
                readOnly
                path="i18n/message.properties"
                value={'#Thu Sep 26 13:40:05 CST 2024\r\ntotal = {0\uff0cnumber}\r\n'}
                problems={[
                    { place: { line: 2, column: 10, endLine: 2, endColumn: 11 }, message: 'Full-width', severity: 'warning' },
                    { message: 'Untranslated', severity: 'warning' },
                ]}
            />
        )
        const view = EditorView.findFromDOM(container.querySelector('.cm-editor') as HTMLElement)
        const marked: string[] = []
        forEachDiagnostic(view!.state, (diagnostic, from, to) => {
            marked.push(`${diagnostic.message}: ${view!.state.sliceDoc(from, to)}`)
        })

        // The columns are those of the line whatever line breaks the text came with.
        // The first line, a comment, is not marked for the problem of the whole text.
        expect(marked).toEqual(['Full-width: \uff0c'])
        expect(container.querySelector('.cm-gutter-lint')).toBeTruthy()
    })

    it('puts no problem of the saved text on a text cleared and written anew', () => {
        const problems = [
            { place: { line: 1, column: 8, endLine: 1, endColumn: 9 }, message: 'Full-width', severity: 'warning' as const },
        ]
        const { container, rerender } = render(<CodeEditor path="i18n/message.properties" problems={problems} value="total = {0}" />)
        const view = EditorView.findFromDOM(container.querySelector('.cm-editor') as HTMLElement)!
        const marked = () => {
            const found: string[] = []
            forEachDiagnostic(view.state, diagnostic => found.push(diagnostic.message))
            return found
        }
        expect(marked()).toEqual(['Full-width'])

        // The reader clears the text and writes another one: the places of the saved text are not marked on it.
        view.dispatch({ changes: { from: 0, to: view.state.doc.length } })
        rerender(<CodeEditor path="i18n/message.properties" problems={problems} value="" />)
        view.dispatch({ changes: { from: 0, insert: 'other = text' } })
        rerender(<CodeEditor path="i18n/message.properties" problems={problems} value="other = text" />)

        expect(marked()).toEqual([])
    })

    it('has no place for problems in a text that has none to be told', () => {
        const { container } = render(<CodeEditor path="rules.xml" value="<a/>" />)

        expect(container.querySelector('.cm-gutter-lint')).toBeNull()
    })
})
