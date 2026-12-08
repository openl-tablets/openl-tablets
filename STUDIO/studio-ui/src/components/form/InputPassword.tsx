import React, { FC, useEffect, useMemo, useState } from 'react'
import { Input as AntdInput, Form } from 'antd'
import type { FormItemProps, FormRule } from 'antd'
import { useRules } from './hooks'
import { getFieldValueProps } from './utils'
import { useTranslation } from 'react-i18next'

type InputProps = {
    name: string | (string | number)[]
    label?: string
    tooltip?: FormItemProps['tooltip']
    disabled?: boolean,
    style?: React.CSSProperties
    formItemStyle?: React.CSSProperties,
    placeholder?: string
    defaultValue?: string
    rules?: FormRule[]
    required?: boolean
    autoComplete?: string
}

const InputPassword: FC<InputProps> = ({
    name,
    label,
    disabled,
    style,
    formItemStyle,
    placeholder,
    required,
    rules = [],
    autoComplete,
    ...rest
}) => {
    const { t } = useTranslation()
    const form = Form.useFormInstance()
    const value = Form.useWatch(name, form)
    const [isDisabled, setIsDisabled] = useState(disabled)
    const [isSecret, setSecret] = useState(false)
    const { allRules } = useRules({ required: required && !isSecret, rules })

    useEffect(() => {
        if (disabled !== undefined) {
            setIsDisabled(disabled)
        }
    }, [disabled])

    useEffect(() => {
        if (value !== null && typeof value === 'object') {
            if (value.readOnly) {
                setIsDisabled(true)
                form.setFieldValue(name, value.value)
            }
            if (value.secret) {
                setSecret(true)
                form.setFieldValue(name, undefined)
            }
        }
    }, [value, form, name])

    const passwordPlaceholder = useMemo(() => {
        if (isSecret && !isDisabled) {
            return t('common:validation.leave_blank')
        }
        return placeholder
    }, [placeholder, isSecret, isDisabled, t])

    return (
        <Form.Item
            getValueProps={(val) => getFieldValueProps(val, { clearSecret: true })}
            label={label}
            name={name}
            rules={allRules}
            {...(formItemStyle !== undefined && { style: formItemStyle })}
            {...rest}
        >
            <AntdInput.Password
                {...(autoComplete !== undefined && { autoComplete })}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(passwordPlaceholder !== undefined && { placeholder: passwordPlaceholder })}
                {...(style !== undefined && { style })}
            />
        </Form.Item>
    )
}

export default InputPassword
