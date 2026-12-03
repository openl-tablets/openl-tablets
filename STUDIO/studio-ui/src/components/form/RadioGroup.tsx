import React, { useEffect, useState } from 'react'
import { Form, Radio as AntdRadio } from 'antd'
import type { FormItemProps } from 'antd'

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
    const form = Form.useFormInstance()
    const value = Form.useWatch(name, form)
    const [isDisabled, setIsDisabled] = useState<boolean>()

    useEffect(() => {
        if (value !== null && typeof value === 'object') {
            if (value.readOnly) {
                setIsDisabled(true)
            }
            form.setFieldValue(name, value.value)
        }
    }, [value])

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
