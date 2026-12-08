import React, { FC, useMemo } from 'react'
import { InputNumber as AntdInputNumber, Form } from 'antd'
import type { FormItemProps, FormRule } from 'antd'
import { useFieldDisabled, useRules } from './hooks'
import { getFieldValueProps } from './utils'

type InputNumberProps = {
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
}

const InputNumber: FC<InputNumberProps> = ({
    name,
    label,
    disabled,
    style,
    formItemStyle,
    placeholder,
    required,
    rules = [],
    ...rest
}) => {
    const isDisabled = useFieldDisabled(name, disabled)
    const { allRules } = useRules({ required, rules })

    const inputStyle = useMemo(() => ({
        width: '100%',
        ...style,
    }), [style])

    return (
        <Form.Item
            getValueProps={getFieldValueProps}
            label={label}
            name={name}
            rules={allRules}
            {...(formItemStyle !== undefined && { style: formItemStyle })}
            {...rest}
        >
            <AntdInputNumber
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(placeholder !== undefined && { placeholder })}
                style={inputStyle}
            />
        </Form.Item>
    )
}

export default InputNumber
