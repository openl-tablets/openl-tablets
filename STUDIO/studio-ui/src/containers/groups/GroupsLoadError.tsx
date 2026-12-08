import { Alert, Button } from 'antd'
import { useTranslation } from 'react-i18next'

/** Says above a list that the groups could not be read, and offers to read them again. */
export const GroupsLoadError = ({ onRetry }: { onRetry: () => void }) => {
    const { t } = useTranslation()
    return (
        <Alert
            closable
            showIcon
            style={{ marginBottom: 16 }}
            title={t('groups:failed_to_load_groups')}
            type="error"
            action={
                <Button onClick={onRetry} size="small" type="primary">
                    {t('groups:retry')}
                </Button>
            }
        />
    )
}
