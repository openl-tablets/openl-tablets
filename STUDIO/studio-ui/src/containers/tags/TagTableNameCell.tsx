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

    useEffect(() => {
        if (editing) {
            inputRef.current!.focus()
        }
    }, [editing])

    // A name left as it was, or left blank, is not sent. The server refuses a name that starts or ends with a space,
    // so the spaces typed around it are dropped.
    const handleChangeName = async (typed: string) => {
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

    const onChangeName = (e: React.ChangeEvent<HTMLInputElement>) => {
        setValue(e.target.value)
    }

    return editing ? (
        <Input
            ref={inputRef}
            onBlur={() => void handleChangeName(value)}
            onChange={onChangeName}
            onPressEnter={() => void handleChangeName(value)}
            value={value}
        />
    ) : (
        <button className="editable-cell-wrap" onClick={toggleEdit} type="button">
            {value}
        </button>
    )
}
