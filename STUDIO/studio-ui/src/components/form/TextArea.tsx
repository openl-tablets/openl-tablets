import React, { FC } from 'react'
import { Form, Input } from 'antd'
import type { FormItemProps, FormRule } from 'antd'
import { useFieldDisabled, useRules } from './hooks'

const { TextArea: AntdTextArea } = Input

type TextAreaProps = {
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
    rows?: number
    /** Stops at the first rule the value breaks, so the field shows one message. */
    validateFirst?: boolean
}

const TextArea: FC<TextAreaProps> = ({
    name,
    label,
    disabled,
    style,
    formItemStyle,
    placeholder,
    required,
    rules = [],
    rows = 4,
    ...rest
}) => {
    const isDisabled = useFieldDisabled(name, disabled)
    const { allRules } = useRules({ required, rules })

    return (
        <Form.Item
            label={label}
            name={name}
            rules={allRules}
            {...(formItemStyle !== undefined && { style: formItemStyle })}
            {...rest}
        >
            <AntdTextArea
                rows={rows}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(placeholder !== undefined && { placeholder })}
                {...(style !== undefined && { style })}
            />
        </Form.Item>
    )
}

export default TextArea
