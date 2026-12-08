import { FormInstance } from 'antd'
import { Field, InputTextField } from '../../global'

interface DefaultSettings {
    basePath?: string
    commentValidationPattern?: string
    invalidCommentMessage: string
    mainBranchOnly?: boolean
}

interface AWSS3Region {
    description: string
    id: string
}

export interface AWSS3RepositorySettings extends DefaultSettings {
    accessKey?: string
    allAllowedRegions?: AWSS3Region[]
    /** The names of the algorithms the server can encrypt with, such as `AWS_KMS`. */
    allSseAlgorithms?: string[]
    bucketName: string
    listenerTimerPeriod: number // "format" : "int32", "minimum" : 1
    regionName: string
    secretKey?: string
    serviceEndpoint?: string,
    sseAlgorithm?: string
    sseKmsKeyId?: string
}

interface AzureBlobRepositorySettings extends DefaultSettings {
    accountKey?: string
    accountName?: string
    listenerTimerPeriod: number // "format" : "int32", "minimum" : 1
    uri: string
}

interface CommonRepositorySettings extends DefaultSettings {
    login?: string
    password?: string
    secure?: boolean
    uri: string
}

interface GitRepositorySettings extends DefaultSettings {
    branch?: string
    connectionTimeout: number // "format" : "int32", "minimum" : 1
    failedAuthenticationSeconds: number // "format" : "int32", "minimum" : 1
    listenerTimerPeriod: number // "format" : "int32", "minimum" : 1
    login?: string
    maxAuthenticationAttempts?: number // "format" : "int32"
    newBranchRegex?: string
    newBranchRegexError?: string
    newBranchTemplate?: string
    password?: string
    protectedBranches?: string
    tagPrefix?: string
    uri: string
}

interface LocalRepositorySettings extends DefaultSettings {
    uri: string
}

export interface RepositoryResponse {
    errorMessage?: string
    id: string
    name: InputTextField
    settings: AWSS3RepositorySettings | AzureBlobRepositorySettings | CommonRepositorySettings | GitRepositorySettings | LocalRepositorySettings
    type: Field<string>
}

export interface FormRefProps {
    getForm: () => FormInstance
    addRepository: () => Promise<void>
    isEditingNewRepository: () => boolean
    hasUnsavedChanges: () => boolean
}
