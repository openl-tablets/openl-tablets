import React, { useEffect, useState } from 'react'
import { apiCall } from '../../services'
import { RepositoryRoles } from './RepositoryRoles'
import { Repository } from '../../types/repositories'

export const DeployRepositoriesTab: React.FC<{ selectedRepositories: string[] }> = ({ selectedRepositories }) => {
    const [deployRepositories, setDeployRepositories] = useState<Repository[]>([])

    useEffect(() => {
        void apiCall('/production-repos').then(setDeployRepositories)
    }, [])

    return <RepositoryRoles kind="deploy" repositories={deployRepositories} selectedRepositories={selectedRepositories} />
}
