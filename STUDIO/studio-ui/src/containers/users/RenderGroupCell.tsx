import React, { FC, useMemo } from 'react'
import { UserDetailsGroup } from '../../types/user'
import { UserGroupType } from '../../constants'
import { Button, Flex, Tag } from 'antd'
import { useTranslation } from 'react-i18next'
import { apiCall } from '../../services'
import { GroupItem } from '../../types/group'
import { pressable } from '../../utils/keyboardActivate'

interface RenderGroupCellProps {
    userGroups?: UserDetailsGroup[]
    notMatchedExternalGroupsCount?: number
    username: string
    groups: GroupItem[]
    /** Opens the group a tag names, in the one drawer the table of the users keeps for its groups. */
    onOpenGroup: (group: SelectedGroup) => void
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
    onOpenGroup,
}) => {
    const { t } = useTranslation()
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

    const onClickGroup = (group: GroupWithColor) => {
        if (group.name.startsWith('+') && !group.type) {
            void fetchExternalUserGroupsNotMatched()
        } else {
            // Handle click on a regular group
            onOpenGroup(allGroups.find((g) => g.name === group.name) ?? { name: group.name })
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
                <Tag
                    key={group.name}
                    {...pressable(() => onClickGroup(group))}
                    style={{ cursor: 'pointer' }}
                    {...(group.color !== undefined && { color: group.color })}
                >
                    {group.name}
                </Tag>
            ))}
            {notMatchedExternalGroups !== null && notMatchedExternalGroupsCount ? (
                <Button onClick={() => setNotMatchedExternalGroups(null)} size="small" type="link">
                    {t('users:collapse_groups')}
                </Button>
            ) : null}
        </Flex>
    )
}
