import React from 'react'
import { Flex, Popover, Space, Spin } from 'antd'

/** Where the popover hangs. The viewport rectangle of the toolbar button that opened it. */
export interface PopoverAnchor {
    left: number
    top: number
    width: number
    height: number
}

interface TableInputPopoverProps {
    open: boolean
    anchor: PopoverAnchor
    /** Width of the popover content in pixels. */
    width: number
    /** Keeps the popover open on an outside click while an action it started is still running. */
    busy?: boolean
    /**
     * Whether what the popover holds is still being collected for the action: the buttons wait under a
     * spinner, so none of them starts the action a second time, and the popover stays open as well.
     */
    collecting?: boolean
    onClose: () => void
    /** The action buttons, right-aligned under the content. */
    footer: React.ReactNode
    children: React.ReactNode
}

/**
 * A drop-down under the button that opened it.
 *
 * The popover is mounted apart from the button, so it hangs under the button by its viewport rectangle. An
 * outside click closes it.
 */
export const TableInputPopover: React.FC<TableInputPopoverProps> = ({
    open,
    anchor,
    width,
    busy,
    collecting,
    onClose,
    footer,
    children,
}) => (
    <Popover
        destroyOnHidden
        arrow={false}
        open={open}
        placement="bottomLeft"
        styles={{ content: { maxHeight: '75vh', overflow: 'auto' } }}
        trigger="click"
        content={(
            <Space orientation="vertical" size="middle" style={{ width }}>
                {children}
                <Spin data-testid="launch-actions" size="small" spinning={collecting ?? false}>
                    <Flex gap="small" justify="flex-end">{footer}</Flex>
                </Spin>
            </Space>
        )}
        onOpenChange={next => {
            if (!next && !busy && !collecting) {
                onClose()
            }
        }}
    >
        <span
            data-testid="table-input-anchor"
            style={{
                position: 'fixed',
                left: anchor.left,
                top: anchor.top,
                width: anchor.width,
                height: anchor.height,
                pointerEvents: 'none',
            }}
        />
    </Popover>
)

export default TableInputPopover
