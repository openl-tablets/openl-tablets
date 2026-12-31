import { render, screen } from '@testing-library/react'
import { Select } from 'antd'
import { useTheme } from 'antd-style'
import { beforeEach, describe, expect, it } from 'vitest'
import { AppStyles } from './App.styles'
import { AppThemeProvider } from './providers/AppThemeProvider'
import { THEME_MODE_KEY } from './utils/themeMode'

const SCROLLBAR_COLOR = '--rc-virtual-list-scrollbar-bg'

const TokenProbe = () => <span data-testid="thumb">{useTheme().colorTextQuaternary}</span>

const renderOpenSelect = () => render(
    <AppThemeProvider>
        <AppStyles />
        <TokenProbe />
        <Select open options={Array.from({ length: 20 }, (_, index) => ({ value: `branch-${index}` }))} />
    </AppThemeProvider>
)

describe('AppStyles', () => {
    beforeEach(() => localStorage.clear())

    it.each(['light', 'dark'])('draws the scrollbar of a drop-down list in the %s appearance', mode => {
        localStorage.setItem(THEME_MODE_KEY, mode)
        renderOpenSelect()

        const color = getComputedStyle(document.documentElement).getPropertyValue(SCROLLBAR_COLOR).trim()
        expect(color).toBe(screen.getByTestId('thumb').textContent)

        // the list itself takes the colour from that property
        const thumb = document.querySelector<HTMLElement>('.ant-select-dropdown [class$="-scrollbar-thumb"]')
        expect(thumb?.style.background).toContain(`var(${SCROLLBAR_COLOR}`)
    })
})
