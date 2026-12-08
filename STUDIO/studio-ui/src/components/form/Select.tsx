import { FC, ReactNode, CSSProperties, useEffect, useState } from 'react'
import { Select as AntdSelect, Form, SelectProps as AntdSelectProps } from 'antd'
import type { FormItemProps, FormRule } from 'antd'
import type { DefaultOptionType } from 'antd/es/select'
import { useFieldDisabled, useRules } from './hooks'
import { getFieldValueProps } from './utils'

/** An option of a select. Unlike an Ant Design one, its value may be a flag: a setting that is on or off. */
export interface SelectOption extends Pick<DefaultOptionType, 'label' | 'disabled' | 'title'> {
    value: string | number | boolean | null;
    /** The options of a group, when this one is a group of them. */
    options?: SelectOption[]
}

interface SelectProps extends Omit<AntdSelectProps, 'filterOption' | 'onSearch' | 'options'> {
    name: string | string[]
    label?: string
    tooltip?: FormItemProps['tooltip']
    options: SelectOption[]
    disabled?: boolean
    style?: CSSProperties
    formItemStyle?: CSSProperties
    defaultValue?: string
    rules?: FormRule[]
    mode?: 'multiple' | 'tags'
    defaultActiveFirstOption?: boolean
    suffix?: ReactNode
    required?: boolean
}

const Select: FC<SelectProps> = ({
    name,
    label,
    options,
    disabled = false,
    style,
    formItemStyle,
    mode,
    onChange,
    onBlur,
    showSearch = false,
    notFoundContent,
    defaultActiveFirstOption = true,
    suffix,
    open,
    tokenSeparators,
    required,
    rules = [],
    placeholder,
    ...rest
}) => {
    const form = Form.useFormInstance()
    const value = Form.useWatch(name, form)
    const isDisabled = useFieldDisabled(name, disabled)
    const [predefinedOptions, setPredefinedOptions] = useState<SelectOption[] | null>(null)
    const { allRules } = useRules({ required, rules })

    useEffect(() => {
        if (Array.isArray(value) && !open && mode === 'tags') {
            setPredefinedOptions(value.map(option => ({
                value: option,
                label: option,
            })))
        }
    }, [value, open, mode])

    return (
        <Form.Item
            getValueProps={getFieldValueProps}
            label={label}
            name={name}
            rules={allRules}
            {...(formItemStyle !== undefined && { style: formItemStyle })}
            {...rest}
        >
            <AntdSelect
                defaultActiveFirstOption={defaultActiveFirstOption}
                options={(predefinedOptions || options) as DefaultOptionType[]}
                showSearch={showSearch}
                {...(isDisabled !== undefined && { disabled: isDisabled })}
                {...(mode !== undefined && { mode })}
                {...(notFoundContent !== undefined && { notFoundContent })}
                {...(onBlur !== undefined && { onBlur })}
                {...(onChange !== undefined && { onChange })}
                {...(open !== undefined && { open })}
                {...(placeholder !== undefined && { placeholder })}
                {...(style !== undefined && { style })}
                {...(suffix !== undefined && { suffix })}
                {...(tokenSeparators !== undefined && { tokenSeparators })}
            />
        </Form.Item>
    )
}

export default Select
