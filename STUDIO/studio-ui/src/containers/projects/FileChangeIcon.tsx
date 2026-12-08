import { DeleteOutlined, EditOutlined, PlusOutlined } from '@ant-design/icons'
import { Tooltip } from 'antd'
import type { ProjectFileChangeType } from '../../services/projectStatus'
import { useStyles } from './FileChangeIcon.styles'

interface FileChangeIconProps {
    type: ProjectFileChangeType
    title: string
}

const iconByType = {
    added: PlusOutlined,
    modified: EditOutlined,
    deleted: DeleteOutlined,
}

export const FileChangeIcon = ({ type, title }: FileChangeIconProps) => {
    const { styles, cx } = useStyles()
    const Icon = iconByType[type]

    return (
        <Tooltip title={title}>
            <span aria-label={title} className={cx(styles.icon, styles[type])}>
                <Icon />
            </span>
        </Tooltip>
    )
}
