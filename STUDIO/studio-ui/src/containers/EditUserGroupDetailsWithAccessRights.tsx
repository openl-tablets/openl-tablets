import React, { useContext, useMemo, useEffect, useState, ReactNode } from 'react'
import { App, Form, type FormProps, Tabs, TabsProps, Divider, Button, Drawer, theme } from 'antd'
import { useTranslation } from 'react-i18next'
import { DisplayUserName, RepositoryType, Role, ROOT_REPOSITORY_ID_MAP } from 'constants/'
import { deriveDisplayNameMode } from 'utils/displayName'
import { DeployRepositoriesTab, DesignRepositoriesTab, ProjectsTab } from '../components/accessManagement'
import { NONE_ROLE_VALUE } from '../components/accessManagement/utils'
import { apiCall } from '../services'
import { LOCAL_LOAD_API_OPTIONS, type ApiCallOptions } from '../services/apiCall'
import { Repository, RepositoryRole, RepositoryRootRole } from '../types/repositories'
import { ProjectRole } from '../types/projects'
import { WarningOutlined } from '@ant-design/icons'
import { EditGroupDetails } from './groups/EditGroupDetails'
import { UserDetailsTab } from './users/UserDatailsTab'
import { GroupItem } from '../types/group'
import { UpdatedUserRequest, UserDetails } from '../types/user'
import { SelectedGroup } from './users/RenderGroupCell'
import { runSequentialCollectErrors } from '../utils/async'
import { useUserStore } from '../store'
import { SystemContext } from '../contexts'
import { jsonRequest } from '../services/requests'

interface EditUserGroupDetailsWithAccessRightsProps {
    isOpenFromParent?: boolean | undefined
    sid?: string | undefined
    isPrincipal?: boolean | undefined
    onClose: () => void
    group?: GroupItem | SelectedGroup | undefined
    user?: UserDetails | undefined
    renderButton?: ((f: () => void) => ReactNode) | undefined
    reloadGroups?: (() => Promise<void>) | undefined
    reloadUsers?: (() => Promise<void>) | undefined
    newUser?: boolean | undefined
}

interface ReposFormValues {
    designRepos: RepositoryRole[]
    deployRepos: RepositoryRole[]
    projects: ProjectRole[]
    designRootRole?: RootRoleFormValue
    deployRootRole?: RootRoleFormValue
}

interface GroupFormValues extends ReposFormValues {
    name: string
    description?: string
    admin?: boolean
    oldName?: string
}

interface UserFormValues extends ReposFormValues {
    username: string
    email?: string
    password?: string | null
    firstName?: string
    lastName?: string
    displayName?: string
    displayNameSelect?: DisplayUserName
}

type FormValues = GroupFormValues | UserFormValues

enum TabKeys {
    DESIGN_REPOSITORIES = 'designRepos',
    DEPLOY_REPOSITORIES = 'deployRepos',
    PROJECTS = 'projects'
}

type RootRoleFormValue = Role | typeof NONE_ROLE_VALUE

/** The role of a user or a group in a repository or a project. */
type RoleOf = Pick<RepositoryRole | ProjectRole, 'id' | 'role'>

/** The design repositories of a drawer that has not read them yet. */
const NO_REPOSITORIES: Repository[] = []

/** The parameter that gives a group a root role, or none when the group is to have no such role. */
const rootRoleParam = (name: 'designRole' | 'prodRole', value?: RootRoleFormValue) =>
    (value && value !== NONE_ROLE_VALUE ? { [name]: value } : {})

/**
 * Options of a read the drawer makes. A failed read is told over the drawer, which goes on without what it asked for;
 * no error page takes the place of the list under it.
 */
const READ_OVER_THE_DRAWER = { suppressErrorPages: true }

/** The headers of a request that changes a role. */
const aclHeaders = () => new Headers({ 'Content-Type': 'application/json', Accept: 'application/json' })

/**
 * The text a failure is reported with: the message of an error, or its name when it has none, and the text of
 * a string, a number or a boolean. Anything else says nothing readable and is reported as unknown.
 */
const failureText = (error: unknown): string => {
    if (error instanceof Error) {
        return error.message || String(error)
    }
    if (typeof error === 'string' || typeof error === 'number' || typeof error === 'boolean') {
        return String(error)
    }
    return 'Unknown error'
}

export const EditUserGroupDetailsWithAccessRights: React.FC<EditUserGroupDetailsWithAccessRightsProps> = ({
    sid,
    isPrincipal,
    isOpenFromParent,
    group,
    user,
    renderButton,
    reloadGroups,
    reloadUsers,
    onClose,
    newUser
}) => {
    const { notification } = App.useApp()
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const { isGroupsManagementEnabled } = useContext(SystemContext)
    const { userProfile, fetchUserProfile } = useUserStore()
    const [form] = Form.useForm()
    const [designRepos, setDesignRepos] = useState<RepositoryRole[]>([])
    const [deployRepos, setDeployRepos] = useState<RepositoryRole[]>([])
    const [projects, setProjects] = useState<ProjectRole[]>([])
    const [rootRepositoryRoles, setRootRepositoryRoles] = useState<Partial<Record<RepositoryType, RepositoryRootRole>>>({})
    const [selectedRepositories, setSelectedRepositories] = useState<string[]>([])
    const [selectedProjects, setSelectedProjects] = useState<string[]>([])
    // Not read yet while undefined.
    const [designRepositories, setDesignRepositories] = React.useState<Repository[] | undefined>()
    const [loadingDesignRepositories, setLoadingDesignRepositories] = React.useState<boolean>(false)
    const [hasErrorOnTab, setHasErrorOnTab] = useState<Partial<Record<TabKeys, boolean>>>({})

    const [isOpen, setIsOpen] = React.useState(false)
    // A save writes the user or the group and then its roles one by one; pressed again meanwhile, it would write
    // them twice.
    const [saving, setSaving] = useState(false)
    // Whether the root roles of the subject were read: a group saved without them would lose the ones it has.
    const [rootRolesRead, setRootRolesRead] = useState(false)

    const [userGroups, setUserGroups] = React.useState<string[]>([])

    /** The query that names the user or the group whose roles are read or written. */
    const aclQuery = (subject?: string) =>
        `sid=${encodeURIComponent(subject ?? '')}${isPrincipal ? '&principal=true' : ''}`

    const isUser = useMemo(() => {
        return newUser || user?.username
    }, [user, newUser])

    /**
     * Reads the roles of the subject the drawer is open for.
     *
     * A failed read was reported by apiCall and gives no roles. An answer that comes once the drawer is closed or
     * open for another subject is dropped: the roles of the form are what a save is weighed against.
     */
    const readRoles = async <T,>(
        url: string,
        isCurrent: () => boolean,
        apply: (roles: T[]) => void,
        options: ApiCallOptions = READ_OVER_THE_DRAWER
    ) => {
        const response: unknown = await apiCall(url, undefined, options)
        if (isCurrent()) {
            apply(Array.isArray(response) ? response : [])
        }
    }

    const fetchReposRoles = (isCurrent: () => boolean) =>
        readRoles<RepositoryRole>(`/acls/repositories?${aclQuery(sid)}`, isCurrent, roles => {
            setDesignRepos(roles.filter(repo => repo.type === RepositoryType.DESIGN))
            setDeployRepos(roles.filter(repo => repo.type === RepositoryType.PROD))
            setSelectedRepositories(roles.map(repo => repo.id))
        })

    const fetchProjectRoles = (isCurrent: () => boolean) =>
        readRoles<ProjectRole>(`/acls/projects?${aclQuery(sid)}`, isCurrent, roles => {
            setProjects(roles)
            setSelectedProjects(roles.map(project => project.id))
        })

    /**
     * Reads the root roles of the subject. A failed read is told over the drawer, and a group cannot be saved then:
     * saving a group writes its root roles, and takes away the ones the drawer did not read.
     */
    const fetchRootRepositoryRoles = async (isCurrent: () => boolean) => {
        try {
            await readRoles<RepositoryRootRole>(`/acls/repositories/roots?${aclQuery(sid)}`, isCurrent, roles => {
                setRootRepositoryRoles(Object.fromEntries(roles.map(rootRole => [rootRole.type, rootRole])))
                setRootRolesRead(true)
            }, LOCAL_LOAD_API_OPTIONS)
        } catch {
            if (isCurrent()) {
                notification.error({
                    title: t('common:error'),
                    description: t('users:failed_to_load_root_repository_roles')
                })
                setRootRepositoryRoles({})
            }
        }
    }

    const fetchDesignRepositories = async () => {
        setLoadingDesignRepositories(true)
        const response: unknown = await apiCall('/repos', undefined, READ_OVER_THE_DRAWER)
            .finally(() => setLoadingDesignRepositories(false))
        // A failed read was reported by apiCall; the drawer goes on without repositories instead of reading again.
        setDesignRepositories(Array.isArray(response) ? response : [])
    }

    const isNewGroup = useMemo(() => {
        return !user && !newUser && !group?.id
    }, [group])

    const isNewUser = useMemo(() => {
        return !user?.username
    }, [user])

    const handleOpenDrawer = () => {
        setIsOpen(true)
    }

    const resetFormAndState = () => {
        form.resetFields()
        setDesignRepos([])
        setDeployRepos([])
        setProjects([])
        setRootRepositoryRoles({})
        setSelectedRepositories([])
        setSelectedProjects([])
        setUserGroups([])
        setHasErrorOnTab({})
    }

    const handleCloseDrawer = () => {
        resetFormAndState()
        setIsOpen(false)
        onClose()
    }

    useEffect(() => {
        if ((isOpenFromParent || isOpen) && !designRepositories && !loadingDesignRepositories) {
            void fetchDesignRepositories()
        }
    }, [isOpenFromParent, isOpen, designRepositories, loadingDesignRepositories])

    useEffect(() => {
        if (!(isOpenFromParent || isOpen) || !(((user || newUser) && sid) || group?.id)) {
            return
        }
        let current = true
        const isCurrent = () => current
        setRootRolesRead(false)
        void fetchReposRoles(isCurrent)
        void fetchProjectRoles(isCurrent)
        void fetchRootRepositoryRoles(isCurrent)
        return () => {
            current = false
        }
    }, [isOpenFromParent, isOpen, group, sid])

    const getUserInitialValues = () => {
        return {
            username: user?.username || '',
            email: user?.email,
            password: '',
            firstName: user?.firstName || '',
            lastName: user?.lastName || '',
            displayName: user?.displayName,
            displayNameSelect: deriveDisplayNameMode(user ?? {}),
        }
    }

    // Entity fields (name, email, etc.) come from the already-resolved props
    // `user`/`group`. They are seeded once on mount and re-seeded only when the
    // entity identity changes — never when async ACL responses arrive. Keeping
    // this split from the access-rights memo prevents late ACL fetches from
    // clobbering values the user has typed in the entity fields.
    const entityInitialValues = useMemo(() => {
        if (isUser) {
            return getUserInitialValues()
        }
        return {
            name: group?.name || '',
            description: group?.description,
            admin: group?.admin,
        }
    }, [isUser, newUser, user, group])

    const accessRightsInitialValues = useMemo(() => {
        const designRootRole = (rootRepositoryRoles[RepositoryType.DESIGN]?.role ?? NONE_ROLE_VALUE)
        const deployRootRole = (rootRepositoryRoles[RepositoryType.PROD]?.role ?? NONE_ROLE_VALUE)
        return {
            designRepos,
            deployRepos,
            projects,
            designRootRole,
            deployRootRole,
        }
    }, [designRepos, deployRepos, projects, rootRepositoryRoles])

    // Merged for the Form's mount-time `initialValues` prop only — setFieldsValue
    // is driven by the two split effects below.
    const initialValues = useMemo(
        () => ({ ...entityInitialValues, ...accessRightsInitialValues }),
        [entityInitialValues, accessRightsInitialValues]
    )

    // Form is mounted only while the Drawer is open (Drawer uses destroyOnHidden).
    // Skip setFieldsValue while the drawer is closed — calling form methods before
    // the <Form> mounts triggers rc-form's "useForm not connected" warning.
    const isDrawerOpen = isOpenFromParent || isOpen

    useEffect(() => {
        if (isDrawerOpen) {
            form.setFieldsValue(entityInitialValues)
        }
    }, [entityInitialValues, form, isDrawerOpen])

    useEffect(() => {
        if (isDrawerOpen) {
            form.setFieldsValue(accessRightsInitialValues)
        }
    }, [accessRightsInitialValues, form, isDrawerOpen])

    useEffect(() => {
        if (isUser) {
            setUserGroups(user?.userGroups?.map((g) => g.name) || [])
        }
    }, [isUser, user])

    /**
     * Brings the roles the server keeps for a kind of resources to the ones of the form.
     *
     * The roles are written one at a time, the removed ones first. A failure does not stop the rest: all of them
     * are counted and reported at once.
     */
    const saveRoles = async (
        resource: 'repositories' | 'projects',
        failure: string,
        saved: RoleOf[],
        wanted: RoleOf[],
        sid: string
    ) => {
        const added = wanted.filter(role => !saved.some(r => r.id === role.id))
        const deleted = saved.filter(role => !wanted.some(r => r.id === role.id))
        const updated = wanted.filter(role => saved.some(r => r.id === role.id && r.role !== role.role))

        const headers = aclHeaders()
        const url = (id: string) => `/acls/${resource}/${id}?${aclQuery(sid)}`
        const put = ({ id, role }: RoleOf) =>
            apiCall(url(id), { method: 'PUT', headers, body: JSON.stringify({ role }) }, LOCAL_LOAD_API_OPTIONS)

        const failures = [
            ...await runSequentialCollectErrors(
                deleted,
                ({ id }) => apiCall(url(id), { method: 'DELETE', headers }, LOCAL_LOAD_API_OPTIONS)
            ),
            ...await runSequentialCollectErrors(added, put),
            ...await runSequentialCollectErrors(updated, put),
        ]
        if (failures.length > 0) {
            notification.error({
                title: t('common:error'),
                description: t('users:some_role_operations_failed', { count: failures.length })
            })
            throw new Error(`${failure}: ${failures.length} operation(s) failed`)
        }
    }

    const saveDesignRepositoriesRoles = async (values: FormValues, sid: string) => {
        return saveRoles('repositories', 'Repository roles', designRepos, values.designRepos, sid)
    }

    const saveDeployRepositoriesRoles = async (values: FormValues, sid: string) => {
        return saveRoles('repositories', 'Repository roles', deployRepos, values.deployRepos, sid)
    }

    const saveRootRepositoriesRoles = async (values: FormValues, sid: string) => {
        const headers = aclHeaders()

        const generateRootURL = (type: RepositoryType) => {
            const rootId = rootRepositoryRoles[type]?.id || ROOT_REPOSITORY_ID_MAP[type]
            return `/acls/repositories/roots/${rootId}?${aclQuery(sid)}`
        }

        const syncRootRole = async (type: RepositoryType, value?: RootRoleFormValue): Promise<void> => {
            const currentRole = rootRepositoryRoles[type]?.role
            const nextRole = value && value !== NONE_ROLE_VALUE ? value : undefined

            if (!nextRole && currentRole) {
                await apiCall(generateRootURL(type), { method: 'DELETE', headers }, LOCAL_LOAD_API_OPTIONS)
                return
            }

            if (nextRole && nextRole !== currentRole) {
                await apiCall(
                    generateRootURL(type),
                    { method: 'PUT', headers, body: JSON.stringify({ role: nextRole }) },
                    LOCAL_LOAD_API_OPTIONS
                )
            }
        }

        // Sequential execution with error accumulation: run both, then report if any failed.
        const ops: Array<{ type: RepositoryType; value?: RootRoleFormValue }> = [
            { type: RepositoryType.DESIGN, ...(values.designRootRole !== undefined && { value: values.designRootRole }) },
            { type: RepositoryType.PROD, ...(values.deployRootRole !== undefined && { value: values.deployRootRole }) }
        ]
        const failures: Array<{ type: RepositoryType; error: unknown }> = []
        for (const { type, value } of ops) {
            try {
                // The roles are written one at a time so a failure of one is reported without racing the other.
                await syncRootRole(type, value) // NOSONAR typescript:S9382
            } catch (e) {
                failures.push({ type, error: e })
            }
        }
        if (failures.length > 0) {
            notification.error({
                title: t('common:error'),
                description: t('users:failed_to_save_root_repository_roles')
            })
            throw new Error(`Root repository roles: ${failures.length} operation(s) failed`)
        }
    }

    const saveProjectRoles = async (values: FormValues, sid: string) => {
        return saveRoles('projects', 'Project roles', projects, values.projects, sid)
    }

    const accessTabs = useMemo(() => [
        {
            label: t('users:design_repositories'),
            key: TabKeys.DESIGN_REPOSITORIES,
            forceRender: true,
            icon: hasErrorOnTab[TabKeys.DESIGN_REPOSITORIES]
                ? <WarningOutlined style={{ color: token.colorError }} />
                : null,
            children: (
                <DesignRepositoriesTab
                    designRepositories={designRepositories ?? NO_REPOSITORIES}
                    selectedRepositories={selectedRepositories}
                />
            )
        },
        {
            label: t('users:deploy_repositories'),
            key: TabKeys.DEPLOY_REPOSITORIES,
            forceRender: true,
            icon: hasErrorOnTab[TabKeys.DEPLOY_REPOSITORIES]
                ? <WarningOutlined style={{ color: token.colorError }} />
                : null,
            children: <DeployRepositoriesTab selectedRepositories={selectedRepositories} />
        },
        {
            label: t('users:projects'),
            key: TabKeys.PROJECTS,
            forceRender: true,
            icon: hasErrorOnTab[TabKeys.PROJECTS]
                ? <WarningOutlined style={{ color: token.colorError }} />
                : null,
            children: <ProjectsTab designRepositories={designRepositories ?? NO_REPOSITORIES} selectedProjects={selectedProjects} />
        }
    ], [hasErrorOnTab, selectedRepositories, selectedProjects, designRepositories, t, token])

    const onFinish = async (values: FormValues) => {
        setSaving(true)
        try {
            let sid
            if (isUser) {
                sid = await saveUser(values as UserFormValues)
            } else {
                sid = await saveGroup(values as GroupFormValues)
            }

            if (!sid) {
                // Specific error (e.g. username already exists) was already shown by apiCall; avoid duplicate generic message
                return
            }

            // Save roles for design and deploy repositories and projects
            // It is mandatory to await each function to ensure that BE updates are done in order
            await saveDesignRepositoriesRoles(values, sid)
            await saveDeployRepositoriesRoles(values, sid)
            if (isUser) {
                // A group gets its root roles with the group itself, see saveGroup.
                await saveRootRepositoriesRoles(values, sid)
            }
            await saveProjectRoles(values, sid)

            // Reload users and groups if necessary
            if (reloadUsers) {
                await reloadUsers()
            }
            if (reloadGroups) {
                await reloadGroups()
            }

            // If the edited user is the current user, refresh profile so "My Profile" and header show updated data
            if (isUser && sid && sid === userProfile?.username) {
                await fetchUserProfile()
            }

            handleCloseDrawer()
        } catch (error) {
            // Nested save functions (saveReposRoles / saveRootRepositoriesRoles /
            // saveProjectRoles) call notification.error before throwing, and
            // apiCall itself notifies on rejection. This fallback guards the edge
            // case where onFinish is interrupted by an error that reached here
            // without a prior notification — surface whatever we have so the user
            // isn't left staring at a silent drawer.
            notification.error({
                title: t('common:error'),
                description: failureText(error),
            })
        } finally {
            setSaving(false)
        }
    }

    const onFinishFailed: FormProps<FormValues>['onFinishFailed'] = errorInfo => {
        const tabsWithErrors = errorInfo.errorFields.reduce<Partial<Record<TabKeys, boolean>>>((acc, field) => {
            const tabKey = field.name[0] as TabKeys
            if (!acc[tabKey]) {
                acc[tabKey] = true
            }
            return acc
        }, {})
        setHasErrorOnTab(tabsWithErrors)
        notification.error({ title: t('common:please_fix_errors_on_highlighted_tabs_before_saving') })
    }

    const onValuesChange = (changedValues: Partial<FormValues>, allValues: FormValues) => {
        const selectedDesignRepos = allValues.designRepos.filter(Boolean).map(repo => repo.id)
        const selectedDeployRepos = allValues.deployRepos.filter(Boolean).map(repo => repo.id)

        setSelectedRepositories([...selectedDesignRepos, ...selectedDeployRepos])
        setSelectedProjects(allValues.projects.filter(Boolean).map(project => project.id))

        if (Object.keys(hasErrorOnTab).length) {
            const changedTab = Object.keys(changedValues)[0] as TabKeys
            if (hasErrorOnTab[changedTab]) {
                setHasErrorOnTab(prev => ({ ...prev, [changedTab]: false }))
            }
        }
    }

    const renderTabBar: TabsProps['renderTabBar'] = (props, DefaultTabBar) => {
        return <DefaultTabBar {...props} />
    }

    const title = useMemo(() => {
        if (isUser) {
            return newUser ? t('users:add_user') : t('users:edit_user')
        }
        return isNewGroup ? t('groups:invite_group') : t('groups:edit_group')
    }, [isUser, newUser, isNewGroup, t])

    const saveUser = async (userData: UserFormValues) => {
        // Form seeds `password` to '' (empty string — React-safe for controlled inputs);
        // coerce back to null before hitting the API so the "no password change"
        // wire contract is preserved.
        const password = userData.password || null
        const updatedUser: UpdatedUserRequest = {
            email: userData.email,
            displayName: userData.displayName,
            firstName: userData.firstName,
            lastName: userData.lastName,
            password,
            ...(isGroupsManagementEnabled && { groups: userGroups }),
        }

        if (isNewUser) {
            updatedUser.username = userData.username
            updatedUser.internalPassword = {
                password
            }
        }

        const url = isNewUser ? '/users' : `/users/${encodeURIComponent(userData.username)}`

        // A refusal, such as for a user another administrator deleted meanwhile, is told over the drawer rather than
        // by an error page in place of the list.
        const response = await apiCall(url, jsonRequest('PUT', updatedUser), { suppressErrorPages: true })

        // apiCall resolves to undefined when the backend rejected the request and
        // has already shown a specific notification (e.g. "username already exists").
        // Return undefined so onFinish can early-exit without duplicating the message.
        return response ? userData.username : undefined
    }

    const saveGroup = async (values: GroupFormValues) => {
        // The server sets the roles of a group on all the design and all the deployment repositories with the group,
        // and takes away the one a request does not name.
        const updatedGroup = {
            ...group,
            // The server keeps a name as it is given, and a space around it would keep it from matching the group
            // an identity provider names.
            name: values.name.trim(),
            description: values.description || '',
            admin: !!values.admin,
            ...rootRoleParam('designRole', values.designRootRole),
            ...rootRoleParam('prodRole', values.deployRootRole),
        } as GroupFormValues

        if (!isNewGroup) {
            updatedGroup.oldName = group?.oldName || updatedGroup.name
        }

        // use URLSearchParams to encode the body
        const encodedBody = new URLSearchParams(Object.entries(updatedGroup).map(([key, value]) => [key, String(value)])).toString()

        const headers = new Headers()
        headers.append('Content-Type', 'application/x-www-form-urlencoded')
        headers.append('Accept', 'application/json')

        // As for a user: a group renamed or deleted meanwhile is told over the drawer, not by an error page.
        const response = await apiCall('/admin/management/groups', {
            method: 'POST',
            headers,
            body: encodedBody,
        }, { suppressErrorPages: true })
        // See saveUser: undefined means apiCall already surfaced a specific error.
        return response ? updatedGroup.name : undefined
    }

    return (
        <>
            {renderButton?.(handleOpenDrawer)}
            <Drawer
                destroyOnHidden
                onClose={handleCloseDrawer}
                open={isOpenFromParent || isOpen}
                size={800}
                title={title}
                extra={
                    <>
                        <Button key="back" onClick={handleCloseDrawer} style={{ marginRight: 20 }}>
                            {t('groups:cancel')}
                        </Button>
                        <Button
                            disabled={!isUser && !isNewGroup && !rootRolesRead}
                            loading={saving}
                            onClick={form.submit}
                            type="primary"
                        >
                            {isNewGroup ? t('common:btn.invite') : t('common:btn.save')}
                        </Button>
                    </>
                }
            >
                <Form
                    form={form}
                    initialValues={initialValues}
                    labelCol={{ sm: { span: 9 } }}
                    onFinish={onFinish}
                    onFinishFailed={onFinishFailed}
                    onValuesChange={onValuesChange}
                >
                    {isUser ? (
                        <UserDetailsTab
                            externalFlags={user?.externalFlags}
                            isNewUser={!!newUser}
                            userProfile={user}
                        />
                    ) : (
                        <EditGroupDetails />
                    )}
                    <Divider titlePlacement="start">{t('common:access_rights')}</Divider>
                    <Tabs items={accessTabs} renderTabBar={renderTabBar} />
                </Form>
            </Drawer>
        </>
    )
}
