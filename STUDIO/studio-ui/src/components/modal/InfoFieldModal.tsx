import React, { useState } from 'react'
import { Button, Modal, theme } from 'antd'
import { InfoCircleOutlined } from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import { pressable } from '../../utils/keyboardActivate'

interface InfoFieldModalProps {
    text: React.ReactNode;
}

export const InfoFieldModal: React.FC<InfoFieldModalProps> = ({ text }) => {
    const { t } = useTranslation()
    const { token } = theme.useToken()
    const [isModalOpen, setIsModalOpen] = useState(false)

    const showModal = () => {
        setIsModalOpen(true)
    }

    const handleClose = () => {
        setIsModalOpen(false)
    }

    return (
        <>
            <InfoCircleOutlined
                {...pressable(showModal)}
                aria-label={t('common:details')}
                style={{ color: token.colorTextTertiary, marginInlineStart: token.marginXXS }}
            />
            <Modal
                footer={[<Button key="ok" onClick={handleClose}>{t('common:btn.ok')}</Button>]}
                onCancel={handleClose}
                open={isModalOpen}
                title={t('common:details')}
            >
                <p>
                    {text}
                </p>
            </Modal>
        </>
    )
}

export default InfoFieldModal
