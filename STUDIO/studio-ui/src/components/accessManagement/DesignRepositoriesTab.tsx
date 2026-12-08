import React from 'react'
import { RepositoryRoles } from './RepositoryRoles'
import { Repository } from '../../types/repositories'

interface DesignRepositoriesTabProps {
    designRepositories: Repository[]
    selectedRepositories: string[]
}

export const DesignRepositoriesTab: React.FC<DesignRepositoriesTabProps> = ({ designRepositories, selectedRepositories }) => (
    <RepositoryRoles kind="design" repositories={designRepositories} selectedRepositories={selectedRepositories} />
)
