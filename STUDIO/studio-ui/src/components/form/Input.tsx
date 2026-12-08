import React, { FC } from 'react'
import { Input as AntdInput, Form } from 'antd'
import type { FormItemProps, FormRule } from 'antd'
import { useFieldDisabled, useRules } from './hooks'
import { getFieldValueProps } from './utils'

type InputProps = {
    name: string | (string | number)[]
    label?: string
    disabled?: boolean,
    tooltip?: FormItemProps['tooltip']
    style?: React.CSSProperties
    placeholder?: string
    hidden?: boolean
    rules?: FormRule[]
    required?: boolean
    autoComplete?: string
    dependencies?: NonNullable<FormItemProps['dependencies']>
}

const Input: FC<InputProps> = ({
    name,
    label,
    disabled,
    style,
    placeholder,
    required,
    rules = [],
    autoComplete,
    ...rest
}) => {
    const isDisabled = useFieldDisabled(name, disabled)
    const { allRules } = useRules({ required, rules })

    return (
        <Form.Item
            getValueProps={getFieldValueProps}
            label={label}
            name={name}
            rules={allRules}
            {...rest}
        >
            <AntdInput
                {...(autoComplete !== undefined && { autoComplete })}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(placeholder !== undefined && { placeholder })}
                {...(style !== undefined && { style })}
            />
        </Form.Item>
    )
}

export default Input
