import React from 'react'
import { Form, Radio as AntdRadio } from 'antd'
import type { FormItemProps } from 'antd'
import { useFieldDisabled } from './hooks'

interface RadioGroupProps {
    label?: string
    name: string
    style?: React.CSSProperties;
    options: { label: string; value: string }[]
    tooltip?: FormItemProps['tooltip']
}

const RadioGroup: React.FC<RadioGroupProps> = ({
    label,
    name,
    style,
    options,
    ...rest
}) => {
    const isDisabled = useFieldDisabled(name)

    return (
        <Form.Item
            label={label}
            name={name}
            {...rest}
        >
            <AntdRadio.Group
                options={options}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(style !== undefined && { style })}
            />
        </Form.Item>
    )
}

export default RadioGroup
