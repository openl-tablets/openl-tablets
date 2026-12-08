import { FC } from 'react'
import { InputNumber as AntdInputNumber, Form } from 'antd'
import type { FormItemProps, FormRule } from 'antd'
import { useFieldDisabled } from './hooks'
import { getFieldValueProps } from './utils'

type InputNumberProps = {
    name: string | (string | number)[]
    label?: string
    tooltip?: FormItemProps['tooltip']
    rules?: FormRule[]
}

const FULL_WIDTH = { width: '100%' }

const InputNumber: FC<InputNumberProps> = ({ name, label, rules = [], ...rest }) => {
    const isDisabled = useFieldDisabled(name)

    return (
        <Form.Item getValueProps={getFieldValueProps} label={label} name={name} rules={rules} {...rest}>
            <AntdInputNumber {...(isDisabled !== undefined && { disabled: isDisabled })} style={FULL_WIDTH} />
        </Form.Item>
    )
}

export default InputNumber
