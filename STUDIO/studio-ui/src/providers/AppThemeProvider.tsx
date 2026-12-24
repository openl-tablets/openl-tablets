import { createContext, useCallback, useContext, useEffect, useMemo, type PropsWithChildren } from 'react'
import { ThemeProvider, useTheme, type CustomTokenParams, type ThemeAppearance } from 'antd-style'
import { theme as antdTheme, type ThemeConfig } from 'antd'
import {
    appearanceOf,
    compactModeSetting,
    themeModeSetting,
    themeNameSetting,
} from '../utils/themeMode'
import { useStoredSetting } from '../hooks/useStoredSetting'
import { appTheme } from '../styles/appTheme'
import { paletteOf } from '../styles/listPageTheme'
import type { ThemeName } from '../styles/themes'
import '../styles/customToken'

interface AppTheme {
    /** Whether the application is laid out in the compact density. */
    compact: boolean
    setCompact: (compact: boolean) => void
    /** The theme whose colours the application is painted in. */
    themeName: ThemeName
    setThemeName: (name: ThemeName) => void
}

const AppThemeContext = createContext<AppTheme>({
    compact: false,
    setCompact: () => {},
    themeName: 'standard',
    setThemeName: () => {},
})

/** The theme and the density the user picked, and the way to change them. */
export const useAppTheme = (): AppTheme => useContext(AppThemeContext)

/**
 * The part of the theme a density decides.
 *
 * Compact is an Ant Design algorithm rather than a set of tokens: it recomputes the paddings, the control
 * heights and the font sizes, so every screen tightens at once. The comfortable density adds nothing —
 * the appearance algorithm alone already describes it.
 *
 * An area with a theme of its own merges this in, or it would lay itself out comfortably inside a compact
 * application.
 */
export const densityTheme = (compact: boolean): ThemeConfig =>
    (compact ? { algorithm: antdTheme.compactAlgorithm } : {})

/**
 * Keeps what the browser draws itself in step with the page. Renders nothing.
 *
 * The scrollbars and the native controls take the appearance in force.
 *
 * The browser's own chrome — the address bar on a phone, the title bar of an installed app — takes the page's
 * surface colour.
 */
const BrowserAppearance = () => {
    const { colorBgContainer, isDarkMode } = useTheme()
    useEffect(() => {
        // On the element itself: index.html paints the remembered appearance there, and no stylesheet overrides it.
        document.documentElement.style.colorScheme = isDarkMode ? 'dark' : 'light'
    }, [isDarkMode])
    useEffect(() => {
        let meta = document.head.querySelector<HTMLMetaElement>('meta[name="theme-color"]')
        if (!meta) {
            meta = document.createElement('meta')
            meta.name = 'theme-color'
            document.head.append(meta)
        }
        meta.content = colorBgContainer
    }, [colorBgContainer])
    return null
}

/**
 * Gives the whole application the theme the user picked, the appearance they picked — light, dark, or the
 * one the operating system asks for — and the density they picked with them.
 *
 * Every choice is restored from browser storage on start and written back whenever it changes, so it
 * survives a reload. The first render is already drawn in the remembered appearance: antd-style would
 * otherwise start light and switch in an effect, which a dark reader sees as a white flash on every load.
 * Under `auto` the provider follows the system and repaints when the system switches. The choices are
 * independent: every theme has a variant for either appearance, worn at either density.
 *
 * The provider adds the algorithm of the appearance, dark or default, to the tokens the theme hands over. The
 * palette of the theme and appearance in force is read off the token it works out, and travels down as the `openl`
 * custom token, so a style that needs a real colour reads it from the theme instead of importing a palette of its
 * own.
 */
export const AppThemeProvider = ({ children }: PropsWithChildren) => {
    const [themeMode, onThemeModeChange] = useStoredSetting(themeModeSetting)
    const [compact, rememberCompact] = useStoredSetting(compactModeSetting)
    const [themeName, rememberThemeName] = useStoredSetting(themeNameSetting)

    const value = useMemo(
        () => ({
            compact,
            setCompact: rememberCompact,
            setThemeName: rememberThemeName,
            themeName,
        }),
        [compact, rememberCompact, rememberThemeName, themeName]
    )

    const theme = useCallback(
        (appearance: ThemeAppearance) => ({
            ...appTheme(themeName, appearance === 'dark'),
            ...densityTheme(compact),
        }),
        [compact, themeName]
    )

    const customToken = useCallback(
        ({ token, isDarkMode }: CustomTokenParams) => ({ openl: paletteOf(token, themeName, isDarkMode) }),
        [themeName]
    )

    return (
        <AppThemeContext.Provider value={value}>
            <ThemeProvider
                customToken={customToken}
                defaultAppearance={appearanceOf(themeMode)}
                onThemeModeChange={onThemeModeChange}
                theme={theme}
                themeMode={themeMode}
            >
                <BrowserAppearance />
                {children}
            </ThemeProvider>
        </AppThemeContext.Provider>
    )
}
