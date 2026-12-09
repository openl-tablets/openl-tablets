import React from 'react'
import { Space } from 'antd'
import {
    DeleteColumnOutlined,
    DeleteRowOutlined,
    InsertRowAboveOutlined,
    InsertRowBelowOutlined,
    InsertRowLeftOutlined,
    InsertRowRightOutlined,
} from '@ant-design/icons'
import { IconAction } from 'components/IconAction'

interface LineActionsProps {
    /** Whether the line runs down the grid, as a column does; a row otherwise. */
    column?: boolean
    index: number
    /** What the buttons say, in the order drawn: insert before, insert after, delete. */
    titles: [string, string, string]
    onInsert: (index: number) => void
    onRemove: (index: number) => void
}

/** The buttons of a row or a column of the grid of a new table: insert a line before it, one after it, delete it. */
export const LineActions: React.FC<LineActionsProps> = ({ column = false, index, titles, onInsert, onRemove }) => (
    <Space.Compact>
        <IconAction
            icon={column ? <InsertRowLeftOutlined /> : <InsertRowAboveOutlined />}
            onClick={() => onInsert(index)}
            size="small"
            title={titles[0]}
        />
        <IconAction
            icon={column ? <InsertRowRightOutlined /> : <InsertRowBelowOutlined />}
            onClick={() => onInsert(index + 1)}
            size="small"
            title={titles[1]}
        />
        <IconAction
            icon={column ? <DeleteColumnOutlined /> : <DeleteRowOutlined />}
            onClick={() => onRemove(index)}
            size="small"
            title={titles[2]}
        />
    </Space.Compact>
)
