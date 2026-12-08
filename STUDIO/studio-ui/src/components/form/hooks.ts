import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Form } from 'antd'
import type { FormItemProps, FormRule } from 'antd'

/** The rules of a field: its own ones, and the one that requires a value when the field is required. */
export const useRules = ({ required, rules = [] }: { required?: boolean | undefined, rules: FormRule[] }) => {
    const { t } = useTranslation()

    const allRules = useMemo(
        () => (required ? [...rules, { required: true, message: t('common:validation.required') }] : rules),
        [required, rules, t]
    )

    return { allRules }
}

/**
 * Whether a field is disabled: as its owner asks, and always when the server sends its value as read-only.
 *
 * <p>The server may send a setting wrapped with its flags (`FieldObject`). The field then keeps the bare value.
 * A list of values is never such a wrapper.
 */
export const useFieldDisabled = (name: NonNullable<FormItemProps['name']>, disabled?: boolean): boolean | undefined => {
    const form = Form.useFormInstance()
    const value = Form.useWatch(name, form)
    const [isDisabled, setIsDisabled] = useState(disabled)

    useEffect(() => {
        if (disabled !== undefined) {
            setIsDisabled(disabled)
        }
    }, [disabled])

    useEffect(() => {
        if (value !== null && typeof value === 'object' && !Array.isArray(value)) {
            if (value.readOnly) {
                setIsDisabled(true)
            }
            form.setFieldValue(name, value.value)
        }
    }, [value, form, name])

    return isDisabled
}
