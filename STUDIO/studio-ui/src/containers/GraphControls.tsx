import type { ReactNode, RefObject } from 'react'
import { Button, Divider, Flex, Space, theme, Tooltip, Typography } from 'antd'
import { AimOutlined, BgColorsOutlined, CloseOutlined, ZoomInOutlined, ZoomOutOutlined } from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import type { Core } from 'cytoscape'
import { pressable } from '../utils/keyboardActivate'
import { zoomBy } from './graphEngine'
import { graphPalette } from './tableGraphTheme'

/** The buttons that fit a graph to its canvas and zoom it. */
export const GraphViewButtons = ({ cyRef }: { cyRef: RefObject<Core | null> }) => {
    const { t } = useTranslation()
    return (
        <Space.Compact>
            <Tooltip title={t('graph:fit')}>
                <Button icon={<AimOutlined />} onClick={() => cyRef.current?.fit(undefined, 30)} />
            </Tooltip>
            <Tooltip title={t('graph:zoom_in')}>
                <Button icon={<ZoomInOutlined />} onClick={() => zoomBy(cyRef.current, 1.2)} />
            </Tooltip>
            <Tooltip title={t('graph:zoom_out')}>
                <Button icon={<ZoomOutOutlined />} onClick={() => zoomBy(cyRef.current, 1 / 1.2)} />
            </Tooltip>
        </Space.Compact>
    )
}

/** The button that shows and hides the legend of a graph. */
export const LegendButton = ({ open, onToggle }: { open: boolean, onToggle: () => void }) => {
    const { t } = useTranslation()
    return (
        <Button icon={<BgColorsOutlined />} onClick={onToggle} type={open ? 'primary' : 'default'}>
            {t('graph:legend.show')}
        </Button>
    )
}

/**
 * The frame of the canvas of a graph. It cuts the handles of a box panned past the canvas off with it, and the handles
 * inside it are placed in the coordinates the graph is drawn in. It clips rather than hides, so a handle that takes the
 * focus does not scroll the canvas away.
 */
export const GraphFrame = ({ children }: { children: ReactNode }) => {
    const { token } = theme.useToken()
    return (
        <div
            style={{
                position: 'relative',
                flex: 1,
                minWidth: 0,
                overflow: 'clip',
                border: `1px solid ${graphPalette(token).hairline}`,
                borderRadius: 8,
            }}
        >
            {children}
        </div>
    )
}

/** The panel beside a graph, telling about the picked node. */
export const GraphSidePanel = ({ children, testId }: { children: ReactNode, testId: string }) => {
    const { token } = theme.useToken()
    return (
        <div
            data-testid={testId}
            style={{ width: 296, overflowY: 'auto', paddingLeft: 12, borderLeft: `1px solid ${graphPalette(token).hairline}` }}
        >
            {children}
        </div>
    )
}

/** A titled part of the panel, left out when it holds nothing. */
export const PanelPart = ({ title, children }: { title: string, children: ReactNode[] }) => (children.length === 0 ? null : (
    <>
        <Divider size="small" />
        <Typography.Text strong>{title}</Typography.Text>
        <Flex vertical gap={2}>{children}</Flex>
    </>
))

/** The name of another node of the graph, which picks that node. */
export const NodeLink = ({ label, onClick }: { label: string, onClick: () => void }) => (
    <Typography.Link {...pressable(onClick)} style={{ maxWidth: '100%' }}>
        <Typography.Text ellipsis={{ tooltip: label }} style={{ color: 'inherit', maxWidth: '100%' }}>{label}</Typography.Text>
    </Typography.Link>
)

/** One line of a legend: a mark of the graph and what it means. */
export const LegendMarker = ({ children, label }: { children: ReactNode, label: string }) => (
    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
        <span style={{ width: 14, display: 'inline-flex', justifyContent: 'center', flex: '0 0 auto' }}>{children}</span>
        <Typography.Text style={{ fontSize: 12 }}>{label}</Typography.Text>
    </div>
)

/** The key of a graph, floating over the corner of its canvas. */
export const GraphLegend = ({ children, onClose, testId }: { children: ReactNode, onClose: () => void, testId: string }) => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const palette = graphPalette(token)
    return (
        <div
            data-testid={testId}
            style={{
                position: 'absolute',
                top: token.marginXS,
                left: token.marginXS,
                zIndex: 2,
                width: 210,
                maxHeight: 'calc(100% - 16px)',
                overflowY: 'auto',
                background: palette.panelBg,
                border: `1px solid ${palette.hairline}`,
                borderRadius: 8,
                boxShadow: palette.panelShadow,
                padding: `${token.paddingXS}px ${token.paddingSM}px`,
            }}
        >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 4 }}>
                <Typography.Text strong style={{ fontSize: 11, letterSpacing: 0.5 }}>
                    {t('graph:legend.show').toUpperCase()}
                </Typography.Text>
                <Button icon={<CloseOutlined />} onClick={onClose} size="small" type="text" />
            </div>
            {children}
        </div>
    )
}
