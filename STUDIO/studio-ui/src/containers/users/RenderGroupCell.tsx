import React, { FC, useMemo } from 'react'
import { UserDetailsGroup } from '../../types/user'
import { UserGroupType } from '../../constants'
import { Button, Flex, Tag } from 'antd'
import { useTranslation } from 'react-i18next'
import { apiCall } from '../../services'
import { GroupItem } from '../../types/group'
import { EditUserGroupDetailsWithAccessRights } from '../EditUserGroupDetailsWithAccessRights'

interface RenderGroupCellProps {
    userGroups?: UserDetailsGroup[]
    notMatchedExternalGroupsCount?: number
    username: string
    groups: GroupItem[]
    reloadGroups: () => Promise<void>
    reloadUsers: () => Promise<void>
    onCloseEditDrawer: () => void
}

interface GroupWithColor extends Omit<UserDetailsGroup, 'type'> {
    color?: string
    type?: UserGroupType
}

export interface SelectedGroup extends Omit<GroupItem, 'id' | 'numberOfMembers'> {
    id?: number
    numberOfMembers?: number
}

const addColorAttribute = (group?: string): string => {
    switch (group) {
        case UserGroupType.Admin:
            return 'red'
        case UserGroupType.External:
            return 'green'
        case UserGroupType.Default:
            return 'blue'
        default:
            return 'default'
    }
}

export const RenderGroupCell: FC<RenderGroupCellProps> = ({
    userGroups,
    groups: allGroups,
    username,
    notMatchedExternalGroupsCount,
    reloadUsers,
    reloadGroups,
    onCloseEditDrawer,
}) => {
    const { t } = useTranslation()
    const [selectedGroup, setSelectedGroup] = React.useState<SelectedGroup>()
    const [notMatchedExternalGroups, setNotMatchedExternalGroups] = React.useState<string[] | null>(null)

    const fetchExternalUserGroupsNotMatched = async () => {
        // A failed read, such as of a user another administrator deleted meanwhile, is told by apiCall over the list,
        // not by an error page in its place; the groups stay folded under their count.
        const url = `/users/${encodeURIComponent(username)}/groups/external?matched=false`
        const response: string[] | undefined = await apiCall(url, undefined, { suppressErrorPages: true })
        if (response) {
            setNotMatchedExternalGroups(response)
        }
    }

    const onClickGroup = (group: GroupWithColor, onOpenEditDrawer: Function) => {
        if (group.name.startsWith('+') && !group.type) {
            void fetchExternalUserGroupsNotMatched()
        } else {
            const matchedGroup = allGroups.find((g) => g.name === group.name)
            if (matchedGroup) {
                setSelectedGroup(matchedGroup)
            } else {
                setSelectedGroup({ name: group.name })
            }
            // Handle click on a regular group
            onOpenEditDrawer()
        }

    }

    const groups = useMemo(() => {
        let allGroups: GroupWithColor[] = []
        // Map user groups to include color attribute
        if (userGroups && userGroups.length > 0) {
            allGroups = userGroups.map((group) => ({
                ...group,
                color: addColorAttribute(group.type),
            }))
        }

        if (notMatchedExternalGroupsCount && notMatchedExternalGroups === null) {
            // Add a special group for not matched external groups
            allGroups.push({
                name: `+${notMatchedExternalGroupsCount}`
            })
        }

        if (notMatchedExternalGroups) {
            // Map not matched external groups to include color attribute
            const notMatchedGroupsWithColor = notMatchedExternalGroups
                .filter(group => !userGroups?.some((g) => g.name === group))
                .map((group) => ({
                    name: group,
                }))
            allGroups = [...allGroups, ...notMatchedGroupsWithColor]
        }

        return allGroups
    }, [userGroups, notMatchedExternalGroups, notMatchedExternalGroupsCount])

    return (
        <Flex wrap gap={4}>
            {groups.map((group) => (
                <EditUserGroupDetailsWithAccessRights
                    key={group.name}
                    group={selectedGroup}
                    onClose={onCloseEditDrawer}
                    reloadGroups={reloadGroups}
                    reloadUsers={reloadUsers}
                    sid={selectedGroup?.name}
                    renderButton={(onOpenEditDrawer) => (
                        <Tag
                            onClick={() => onClickGroup(group, onOpenEditDrawer)}
                            style={{ cursor: 'pointer' }}
                            {...(group.color !== undefined && { color: group.color })}
                        >
                            {group.name}
                        </Tag>
                    )}
                />
            ))}
            {notMatchedExternalGroups !== null && notMatchedExternalGroupsCount ? (
                <Button onClick={() => setNotMatchedExternalGroups(null)} size="small" type="link">
                    {t('users:collapse_groups')}
                </Button>
            ) : null}
        </Flex>
    )
}
