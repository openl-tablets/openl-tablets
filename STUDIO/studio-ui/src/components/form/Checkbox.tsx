import { FC } from 'react'
import { Checkbox as AntdCheckbox, Form } from 'antd'
import type { FormItemProps } from 'antd'
import { useFieldDisabled } from './hooks'

type CheckboxProps = {
    name: string | string[]
    label?: string
    tooltip?: FormItemProps['tooltip']
    valuePropName?: string
}

const Checkbox: FC<CheckboxProps> = ({ name, label, tooltip, valuePropName = 'checked' }) => {
    const isDisabled = useFieldDisabled(name)

    return (
        <Form.Item label={label} name={name} tooltip={tooltip} valuePropName={valuePropName}>
            <AntdCheckbox {...(isDisabled !== undefined && { disabled: isDisabled })} />
        </Form.Item>
    )
}

export default Checkbox
