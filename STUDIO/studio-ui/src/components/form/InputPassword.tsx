import { FC, useEffect, useState } from 'react'
import { Input as AntdInput, Form } from 'antd'
import type { FormRule } from 'antd'
import { useRules } from './hooks'
import { getFieldValueProps } from './utils'
import { useTranslation } from 'react-i18next'

type InputProps = {
    name: string | (string | number)[]
    label?: string
    rules?: FormRule[]
    required?: boolean
    autoComplete?: string
}

const InputPassword: FC<InputProps> = ({
    name,
    label,
    required,
    rules = [],
    autoComplete,
    ...rest
}) => {
    const { t } = useTranslation()
    const form = Form.useFormInstance()
    const value = Form.useWatch(name, form)
    const [isDisabled, setIsDisabled] = useState(false)
    const [isSecret, setSecret] = useState(false)
    const { allRules } = useRules({ required: required && !isSecret, rules })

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

    const placeholder = isSecret && !isDisabled ? t('common:validation.leave_blank') : undefined

    return (
        <Form.Item
            getValueProps={(val) => getFieldValueProps(val, { clearSecret: true })}
            label={label}
            name={name}
            rules={allRules}
            {...rest}
        >
            <AntdInput.Password
                {...(autoComplete !== undefined && { autoComplete })}
                disabled={isDisabled}
                {...(placeholder !== undefined && { placeholder })}
            />
        </Form.Item>
    )
}

export default InputPassword
