import { useEffect, useState } from 'react'
import { App } from 'antd'
import { RepositoryDataType } from './constants'
import { apiCall } from '../../services'
import { EmptyError, LOCAL_LOAD_API_OPTIONS } from '../../services/apiCall'
import { errorMessage } from '../../utils/errorMessage'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { RepositoryResponse } from './index'
import { jsonRequest, mergePatch } from '../../services/requests'

export const useRepositoryConfiguration = (repositoryDataType: RepositoryDataType) => {
    const { notification } = App.useApp()
    const { t } = useTranslation()
    const [configuration, setConfiguration] = useState<RepositoryResponse | RepositoryResponse[] | null>(null)
    const [searchParams, setSearchParams] = useSearchParams()
    const [isLoading, setIsLoading] = useState<boolean>(false)

    const setURLSearchParam = (repositoryID: string) => {
        searchParams.set('r', repositoryID)
        setSearchParams(searchParams)
    }

    // A refused change is told here, over the form that is kept, rather than by an error page in its place. An expired
    // session is answered by the login prompt, and its error carries no message to tell.
    const reportRefusal = (error: unknown) => {
        if (!(error instanceof EmptyError)) {
            notification.error({ title: `${t('common:error')}: ${errorMessage(error)}` })
        }
    }

    const fetchConfiguration = async () => {
        setIsLoading(true)
        const response = await apiCall(`/admin/settings/repos/${repositoryDataType}`).finally(() => setIsLoading(false))
        setConfiguration(response)
    }

    // A failed read is told by apiCall over the form, which keeps what it shows, and answers with nothing. The template
    // is only read, so the projects and files kept for the other pages stay.
    const fetchRepositoryConfigurationTemplate = async (repositoryType: string) => {
        return await apiCall(`/admin/settings/repos/${repositoryDataType}/template`, jsonRequest('POST', {
            type: repositoryType
        }), { suppressErrorPages: true, skipWorkspaceEvent: true })
    }

    const updateRepositoryConfiguration = async (values: unknown) => {
        return await apiCall(`/admin/settings/repos/${repositoryDataType}`, mergePatch(values), LOCAL_LOAD_API_OPTIONS).then(() => {
            notification.success({
                title: t('repository:notifications.configuration_applied'),
                description: t('repository:notifications.configuration_applied_description'),
            })
            window.location.reload()
        }).catch((error: unknown) => {
            reportRefusal(error)
            throw error
        })
    }

    const deleteRepositoryConfiguration = async (id: string) => {
        return await apiCall(`/admin/settings/repos/${repositoryDataType}/${id}`, {
            method: 'DELETE'
        }, LOCAL_LOAD_API_OPTIONS).then(() => {
            notification.success({
                title: t('repository:notifications.repository_deleted'),
                description: t('repository:notifications.repository_deleted_description'),
            })
            window.location.reload()
        }).catch(reportRefusal)
    }

    useEffect(() => {
        void fetchConfiguration()
    }, [repositoryDataType])

    return {
        isLoading,
        configuration,
        fetchRepositoryConfigurationTemplate,
        updateRepositoryConfiguration,
        deleteRepositoryConfiguration,
        setURLSearchParam
    }
}
