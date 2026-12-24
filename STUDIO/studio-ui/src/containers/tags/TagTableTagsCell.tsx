import React, { useEffect, useRef, useState } from 'react'
import { Input, InputRef, Space, Tag as AntTag, Tooltip } from 'antd'
import { PlusOutlined } from '@ant-design/icons'
import { useTranslation } from 'react-i18next'
import { onActivate } from '../../utils/keyboardActivate'

export interface Tag {
    id: number;
    name: string;
    tagTypeId: number;
}

export interface TagActions {
    createTag: (tagName: string, tagTypeId: number) => void;
    updateTag: (tag: Tag) => void;
    deleteTag: (tag: Tag) => void;
}

interface TagListProps extends TagActions {
    tags: Tag[];
    tagTypeId: number;
}

export const TagTableTagsCell: React.FC<TagListProps> = ({ tags, tagTypeId, createTag, updateTag, deleteTag }) => {
    const { t } = useTranslation()
    const [inputVisible, setInputVisible] = useState(false)
    const [inputValue, setInputValue] = useState('')
    // The tag being renamed, by its id: the list may change while the field is open.
    const [editedTagId, setEditedTagId] = useState<number | null>(null)
    const [editInputValue, setEditInputValue] = useState('')
    const inputRef = useRef<InputRef>(null)
    const editInputRef = useRef<InputRef>(null)

    // Escape closed a field: leaving it, as its closing may be told, must not send what was typed.
    const escaped = useRef(false)
    useEffect(() => {
        escaped.current = false
    })

    useEffect(() => {
        if (inputVisible) {
            inputRef.current?.focus()
        }
    }, [inputVisible])

    useEffect(() => {
        editInputRef.current?.focus()
    }, [editInputValue])

    const handleClose = (removedTagId: number) => {
        const tag = tags.find((tag) => tag.id === removedTagId)
        if (tag) {
            deleteTag(tag)
        }
    }

    const showInput = () => {
        setInputVisible(true)
    }

    const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
        setInputValue(e.target.value)
    }

    // The server refuses a name that starts or ends with a space, so the spaces typed around a value are dropped.
    const handleInputConfirm = () => {
        if (escaped.current) {
            return
        }
        const name = inputValue.trim()
        if (name) {
            createTag(name, tagTypeId)
        }
        setInputVisible(false)
        setInputValue('')
    }

    const handleEditInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
        setEditInputValue(e.target.value)
    }

    // A value left as it was, or left blank, is not sent.
    const handleEditInputConfirm = () => {
        if (escaped.current) {
            return
        }
        const edited = tags.find(tag => tag.id === editedTagId)
        const name = editInputValue.trim()
        if (edited && name !== '' && name !== edited.name) {
            updateTag({ id: edited.id, name, tagTypeId })
        }
        setEditedTagId(null)
        setEditInputValue('')
    }

    /**
     * Escape closes the field a value is typed in, and sends nothing: a new value is not added, a renamed one
     * stays.
     */
    const closeOnEscape = (e: React.KeyboardEvent) => {
        if (e.key === 'Escape') {
            escaped.current = true
            setInputVisible(false)
            setInputValue('')
            setEditedTagId(null)
            setEditInputValue('')
        }
    }

    const tagInputStyle: React.CSSProperties = {
        width: 64,
        height: 22,
        verticalAlign: 'top',
        cursor: 'text',
    }

    const tagPlusStyle: React.CSSProperties = {
        height: 22,
        borderStyle: 'dashed',
        cursor: 'pointer',
    }

    return (
        <Space wrap size={[4, 8]}>
            {tags.map(tag => {
                if (editedTagId === tag.id) {
                    return (
                        <Input
                            key={tag.id}
                            ref={editInputRef}
                            onBlur={handleEditInputConfirm}
                            onChange={handleEditInputChange}
                            onKeyDown={closeOnEscape}
                            onPressEnter={handleEditInputConfirm}
                            size="small"
                            style={tagInputStyle}
                            value={editInputValue}
                        />
                    )
                }
                const isLongTag = tag.name.length > 20
                const tagElem = (
                    <AntTag
                        key={tag.id}
                        closable
                        onClose={() => handleClose(tag.id)}
                        style={{ userSelect: 'none', cursor: 'text' }}
                    >
                        {/* Renamed by a double click, or by Enter or Space once the name has the focus. */}
                        <span
                            role="button"
                            tabIndex={0}
                            onDoubleClick={(e) => {
                                setEditedTagId(tag.id)
                                setEditInputValue(tag.name)
                                e.preventDefault()
                            }}
                            onKeyDown={onActivate(() => {
                                setEditedTagId(tag.id)
                                setEditInputValue(tag.name)
                            })}
                        >
                            {isLongTag ? `${tag.name.slice(0, 20)}...` : tag.name}
                        </span>
                    </AntTag>
                )
                return isLongTag ? (
                    <Tooltip key={tag.id} title={tag.name}>
                        {tagElem}
                    </Tooltip>
                ) : (
                    tagElem
                )
            })}
            {inputVisible ? (
                <Input
                    ref={inputRef}
                    onBlur={handleInputConfirm}
                    onChange={handleInputChange}
                    onKeyDown={closeOnEscape}
                    onPressEnter={handleInputConfirm}
                    size="small"
                    style={tagInputStyle}
                    type="text"
                    value={inputValue}
                />
            ) : (
                <AntTag
                    icon={<PlusOutlined />}
                    onClick={showInput}
                    onKeyDown={onActivate(showInput)}
                    role="button"
                    style={tagPlusStyle}
                    tabIndex={0}
                >
                    {t('tags:add_tag')}
                </AntTag>
            )}
        </Space>
    )
}
