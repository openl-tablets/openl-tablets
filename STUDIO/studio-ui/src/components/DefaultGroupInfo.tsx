import React, { useContext } from 'react'
import { Flex, Tag, Tooltip, Typography, theme } from 'antd'
import { InfoCircleOutlined } from '@ant-design/icons'
import { Trans, useTranslation } from 'react-i18next'
import { SystemContext } from '../contexts'
import { useDefaultGroup } from '../hooks/useDefaultGroup'
import { useGroups } from '../containers/groups/useGroups'

/**
 * The colour of the tag: neutral while the groups load or when they failed to load, orange for a missing group, red
 * for administrators.
 */
const tagColorOf = (groupsUnknown: boolean, groupNotFound: boolean, isAdminGroup: boolean) => {
    if (groupsUnknown) {
        return 'default'
    }
    if (groupNotFound) {
        return 'orange'
    }
    return isAdminGroup ? 'red' : 'blue'
}

/**
 * Displays the current Default Group value with a tooltip explaining what it is and how to change it.
 * Renders nothing in Single-User mode or when the default group cannot be loaded.
 * Tag is red when the default group is an administrators group.
 * Tag is orange (warning) when the default group name is set but the group no longer exists in the list.
 * Tag is neutral (grey) while groups are still loading, or when they failed to load, to avoid showing a wrong color.
 */
export const DefaultGroupInfo: React.FC = () => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const { systemSettings, isGroupsManagementEnabled } = useContext(SystemContext)
    const { defaultGroupName, loading, failed } = useDefaultGroup(systemSettings)
    const { groups, loading: groupsLoading, error: groupsError } = useGroups()

    if (!isGroupsManagementEnabled) {
        return null
    }

    if (loading || failed) {
        return null
    }

    const hasGroup = Boolean(defaultGroupName?.trim())
    const defaultGroup = hasGroup ? groups.find((g) => g.name === defaultGroupName) : undefined
    const groupsUnknown = groupsLoading || groupsError !== null
    const groupNotFound = hasGroup && !groupsUnknown && defaultGroup === undefined
    const isAdminGroup = defaultGroup?.admin === true
    const tagColor = tagColorOf(hasGroup && groupsUnknown, groupNotFound, isAdminGroup)
    const tag = <Tag color={tagColor}>{defaultGroupName}</Tag>
    const groupTag = groupNotFound
        ? <Tooltip title={t('security:default_group_not_found')}>{tag}</Tooltip>
        : tag

    return (
        <Flex
            align="center"
            gap="middle"
            style={{
                marginBottom: token.margin,
                padding: `${token.paddingXS}px ${token.paddingSM}px`,
                background: token.colorFillQuaternary,
                borderRadius: token.borderRadiusLG,
            }}
        >
            <Typography.Text type="secondary">
                {t('security:default_group')}:
            </Typography.Text>
            {hasGroup ? groupTag : (
                <Typography.Text italic type="secondary">
                    {t('security:default_group_none')}
                </Typography.Text>
            )}
            <Tooltip title={<Trans components={{ strong: <strong /> }} i18nKey="security:default_group_tooltip" />}>
                <InfoCircleOutlined
                    aria-label={t('security:default_group_info_aria')}
                    style={{ color: 'var(--ant-color-text-tertiary)', cursor: 'help' }}
                />
            </Tooltip>
        </Flex>
    )
}
