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
    formItemStyle?: React.CSSProperties,
    placeholder?: string
    defaultValue?: string
    hidden?: boolean
    rules?: FormRule[]
    required?: boolean
    type?: string
    autoComplete?: string
    dependencies?: NonNullable<FormItemProps['dependencies']>
}

const Input: FC<InputProps> = ({
    name,
    label,
    disabled,
    style,
    formItemStyle,
    placeholder,
    required,
    rules = [],
    type,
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
            {...(formItemStyle !== undefined && { style: formItemStyle })}
            {...rest}
        >
            <AntdInput
                {...(autoComplete !== undefined && { autoComplete })}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(placeholder !== undefined && { placeholder })}
                {...(style !== undefined && { style })}
                {...(type !== undefined && { type })}
            />
        </Form.Item>
    )
}

export default Input
