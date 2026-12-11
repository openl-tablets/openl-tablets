import React, { useEffect, useMemo, useState } from 'react'
import { Divider, Form } from 'antd'
import { apiCall } from '../../services'
import { Checkbox, Input, Select } from '../../components'
import { useTranslation } from 'react-i18next'

interface FormValues {
    name: string
    description: string
    admin: boolean
}

export const EditGroupDetails: React.FC = () => {
    const { t } = useTranslation()
    const [searchString, setSearchString] = useState('')
    const [externalGroups, setExternalGroups] = useState<string[]>([])
    const form = Form.useFormInstance<FormValues>()

    // The matches of the text typed last are offered: those of an earlier text that answer late are dropped. A failed
    // search is told by apiCall over the drawer, not by an error page in place of the list; the matches shown stay.
    useEffect(() => {
        if (!searchString) {
            return undefined
        }
        let current = true
        void apiCall(`/admin/management/groups/external?search=${encodeURIComponent(searchString)}`, undefined,
            { suppressErrorPages: true })
            .then((response: string[] | undefined) => {
                if (current && response) {
                    setExternalGroups(response)
                }
            })
        return () => {
            current = false
        }
    }, [searchString])

    const handleSearch = (newValue: string) => {
        setSearchString(newValue)
    }

    const handleChange = (newValue: string) => {
        if (newValue) {
            setSearchString('')
            form.setFieldsValue({ name: newValue })
        }
    }

    const onBlurNameField = () => {
        if (searchString) {
            form.setFieldsValue({ name: searchString })
        }
    }

    const groupOptions = useMemo(() => {
        return externalGroups.map(group => ({
            value: group,
            label: group,
        }))
    }, [externalGroups])

    return (
        <>
            <Divider titlePlacement="start">{t('common:details')}</Divider>
            <Select
                defaultActiveFirstOption={false}
                label={t('groups:name')}
                name="name"
                notFoundContent={null}
                onBlur={onBlurNameField}
                onChange={handleChange}
                options={groupOptions}
                showSearch={{ filterOption: false, onSearch: handleSearch }}
                style={{ width: '100%' }}
                suffix={null}
                rules={[
                    { required: true, whitespace: true, message: t('groups:name_required') },
                    { max: 65, message: t('groups:group_name_max_length') }
                ]}
            />
            <Input
                label={t('groups:description')}
                name="description"
                rules={[{ max: 200, message: t('groups:description_max_length') }]}
            />
            <Checkbox label={t('groups:admin')} name="admin" valuePropName="checked" />
        </>
    )
}
