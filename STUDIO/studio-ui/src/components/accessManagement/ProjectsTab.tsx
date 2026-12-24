import React, { useEffect, useMemo } from 'react'
import { getProjects } from '../../services/repositories'
import { App, Button, Form, Select, Space } from 'antd'
import { MinusCircleOutlined, PlusOutlined } from '@ant-design/icons'
import { PROJECT_SEARCH, roleOptions } from './utils'
import { Project } from '../../types/projects'
import { SelectOption } from '../form/Select'
import { useTranslation } from 'react-i18next'
import { Repository } from '../../types/repositories'

interface ProjectsTabProps {
    designRepositories: Repository[]
    selectedProjects: string[]
}

/** The label of the group of the projects of a repository: its name, or else its id, capitalized. */
const repositoryLabelOf = (repositoryId: string | undefined, designRepositories: Repository[]) => {
    const designRepository = designRepositories.find(option => option.id === repositoryId)
    if (designRepository) {
        return designRepository.name
    }
    const id = (repositoryId || '').trim()
    return id ? id.charAt(0).toUpperCase() + id.slice(1) : 'Unknown Repository'
}

/**
 * The projects grouped by the repository they are stored in, each group in the order of its first project.
 *
 * A project whose name another project of its repository has too, in another folder, tells its path after the name,
 * so the two are told apart.
 */
export const groupByRepository = (projects: Project[], designRepositories: Repository[]): SelectOption[] => {
    const groups = new Map<string, SelectOption>()
    const namesakes = Map.groupBy(projects, project => JSON.stringify([project.repository, project.name]))
    const labelOf = (project: Project): string => {
        const repeats = (namesakes.get(JSON.stringify([project.repository, project.name])) ?? []).length > 1
        return repeats && project.path ? `${project.name} (${project.path})` : project.name
    }
    projects.forEach(project => {
        let group = groups.get(project.repository)
        if (!group) {
            group = {
                label: repositoryLabelOf(project.repository, designRepositories),
                title: project.repository,
                value: null,
                options: [],
            }
            groups.set(project.repository, group)
        }
        group.options?.push({ label: labelOf(project), value: project.id })
    })
    return [...groups.values()]
}

export const ProjectsTab: React.FC<ProjectsTabProps> = ({ designRepositories, selectedProjects }) => {
    const { notification } = App.useApp()
    const { t } = useTranslation()
    const [projectList, setProjectList] = React.useState<Project[]>([])

    useEffect(() => {
        // Every project, not a page of them: a role may be granted on any; the repositories only name the groups
        getProjects({ unpaged: true, sort: 'name', fields: 'id,name,repository,path' })
            .then(page => setProjectList(page.content))
            .catch((error: unknown) => {
                const errorMessage = error instanceof Error ? error.message : t('users:failed_to_load_projects')
                notification.error({
                    title: t('common:error') || 'Error',
                    description: errorMessage
                })
            })
    }, [notification, t])

    const projects = useMemo(
        () => groupByRepository(projectList, designRepositories),
        [projectList, designRepositories]
    )

    const projectsOptions = useMemo(() => {
        return projects.map(project => {
            return {
                label: project.label,
                ...(project.title !== undefined && { title: project.title }),
                options: (project.options ?? []).map(option => ({
                    label: option.label,
                    value: option.value,
                    disabled: selectedProjects.includes(option.value as string)
                })),
            }
        })
    }, [projects, selectedProjects])

    return (
        <Form.List name="projects">
            {(fields, { add, remove }) => (
                <>
                    {fields.map(({ key, name, ...restField }) => (
                        <Space key={key} align="baseline" style={{ display: 'flex', marginBottom: 8 }}>
                            <Form.Item
                                {...restField}
                                name={[name, 'id']}
                                rules={[{ required: true, message: t('common:select_project') }]}
                            >
                                <Select
                                    options={projectsOptions}
                                    placeholder={t('common:project')}
                                    showSearch={PROJECT_SEARCH}
                                    style={{ width: 250 }}
                                />
                            </Form.Item>
                            <Form.Item
                                {...restField}
                                name={[name, 'role']}
                                rules={[{ required: true, message: t('common:select_role') }]}
                            >
                                <Select options={roleOptions} placeholder={t('common:role_t')} style={{ width: 250 }} />
                            </Form.Item>
                            <Button
                                aria-label={t('common:btn.delete')}
                                icon={<MinusCircleOutlined />}
                                onClick={() => remove(name)}
                                type="text"
                            />
                        </Space>
                    ))}
                    <Form.Item>
                        <Button block icon={<PlusOutlined />} onClick={() => add()} type="dashed">
                            {t('common:add_role')}
                        </Button>
                    </Form.Item>
                </>
            )}
        </Form.List>
    )
}
