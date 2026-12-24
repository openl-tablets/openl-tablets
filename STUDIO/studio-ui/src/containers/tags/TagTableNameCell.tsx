import React, { FC, useEffect, useRef, useState } from 'react'
import { Input, InputRef } from 'antd'

interface TagTableNameCellProps {
    name: string;
    onChange: (name: string) => boolean | Promise<boolean>;
}

export const TagTableNameCell: FC<TagTableNameCellProps> = ({ name, onChange }) => {
    const inputRef = useRef<InputRef>(null)
    const [editing, setEditing] = useState(false)
    const [value, setValue] = useState(name)
    // A tag type renamed elsewhere shows its new name.
    const [givenName, setGivenName] = useState(name)
    if (givenName !== name) {
        setGivenName(name)
        setValue(name)
    }

    const toggleEdit = () => {
        setEditing(!editing)
    }

    // Escape closed the field: leaving it, as its closing may be told, must not send what was typed.
    const escaped = useRef(false)
    useEffect(() => {
        escaped.current = false
    })

    useEffect(() => {
        if (editing) {
            inputRef.current!.focus()
        }
    }, [editing])

    // A name left as it was, or left blank, is not sent. The server refuses a name that starts or ends with a space,
    // so the spaces typed around it are dropped.
    const handleChangeName = async (typed: string) => {
        if (escaped.current) {
            return
        }
        toggleEdit()
        const nextName = typed.trim()
        if (nextName === '' || nextName === name) {
            setValue(name)
            return
        }
        const result = await onChange(nextName)
        if (!result) {
            setValue(name)
        }
    }

    /** Escape closes the field on the name as it was, and sends nothing. */
    const closeOnEscape = (e: React.KeyboardEvent) => {
        if (e.key === 'Escape') {
            escaped.current = true
            setValue(name)
            setEditing(false)
        }
    }

    const onChangeName = (e: React.ChangeEvent<HTMLInputElement>) => {
        setValue(e.target.value)
    }

    return editing ? (
        <Input
            ref={inputRef}
            onBlur={() => void handleChangeName(value)}
            onChange={onChangeName}
            onKeyDown={closeOnEscape}
            onPressEnter={() => void handleChangeName(value)}
            value={value}
        />
    ) : (
        <button className="editable-cell-wrap" onClick={toggleEdit} type="button">
            {value}
        </button>
    )
}
