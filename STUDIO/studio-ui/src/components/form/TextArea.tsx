import { FC } from 'react'
import { Form, Input } from 'antd'
import type { FormRule } from 'antd'
import { useFieldDisabled, useRules } from './hooks'

const { TextArea: AntdTextArea } = Input

type TextAreaProps = {
    name: string | (string | number)[]
    label?: string
    placeholder?: string
    rules?: FormRule[]
    required?: boolean
    rows?: number
    /** Stops at the first rule the value breaks, so the field shows one message. */
    validateFirst?: boolean
}

const TextArea: FC<TextAreaProps> = ({
    name,
    label,
    placeholder,
    required,
    rules = [],
    rows = 4,
    ...rest
}) => {
    const isDisabled = useFieldDisabled(name)
    const { allRules } = useRules({ required, rules })

    return (
        <Form.Item
            label={label}
            name={name}
            rules={allRules}
            {...rest}
        >
            <AntdTextArea
                rows={rows}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(placeholder !== undefined && { placeholder })}
            />
        </Form.Item>
    )
}

export default TextArea
