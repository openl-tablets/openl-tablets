import React, { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { notifyLoadFailure } from '../../services/apiCall'
import { getProductionRepositories } from '../../services/deployments'
import { RepositoryRoles } from './RepositoryRoles'
import { Repository } from '../../types/repositories'

export const DeployRepositoriesTab: React.FC<{ selectedRepositories: string[] }> = ({ selectedRepositories }) => {
    const { t } = useTranslation()
    const [deployRepositories, setDeployRepositories] = useState<Repository[]>([])

    useEffect(() => {
        getProductionRepositories()
            .then(setDeployRepositories)
            .catch((error: unknown) => notifyLoadFailure(t('repository:deployments.repositories_load_failed'), error))
    }, [t])

    return <RepositoryRoles kind="deploy" repositories={deployRepositories} selectedRepositories={selectedRepositories} />
}
