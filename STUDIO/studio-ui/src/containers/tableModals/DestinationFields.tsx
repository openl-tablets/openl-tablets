import { useMemo } from 'react'
import { FieldRow } from 'components/FieldRow'
import { SuggestInput } from 'components/SuggestInput'
import { asOptions, toSortedOptions, type ModuleOption } from './shared'
import { useSharedStyles } from './sharedStyles'

interface DestinationFieldsProps {
    /** What the ids of the two fields start with, such as `create-table`. */
    idPrefix: string
    moduleLabel: string
    sheetLabel: string
    /** The modules of the project, offered while one is typed. */
    modules: ModuleOption[]
    /** The sheets of the chosen module, offered while one is typed. */
    sheets: readonly string[]
    module: string
    sheet: string
    onModuleChange: (module: string) => void
    onSheetChange: (sheet: string) => void
}

/** Where a table is written: the module and the sheet of it, each picked of those there are or named anew. */
export const DestinationFields = ({
    idPrefix,
    moduleLabel,
    sheetLabel,
    modules,
    sheets,
    module,
    sheet,
    onModuleChange,
    onSheetChange,
}: DestinationFieldsProps) => {
    const { styles: shared } = useSharedStyles()
    // Kept while the lists stay the same, so a keystroke anywhere in the dialog does not hand the fields a new array,
    // which makes them flatten and filter a list of the whole project anew.
    const moduleOptions = useMemo(() => toSortedOptions(modules), [modules])
    const sheetOptions = useMemo(() => asOptions(sheets), [sheets])

    return (
        <div className={shared.fields}>
            <FieldRow required htmlFor={`${idPrefix}-module`} label={moduleLabel}>
                <SuggestInput
                    className={shared.fullWidth}
                    data-testid={`${idPrefix}-module`}
                    id={`${idPrefix}-module`}
                    onChange={onModuleChange}
                    options={moduleOptions}
                    value={module}
                />
            </FieldRow>
            <FieldRow required htmlFor={`${idPrefix}-sheet`} label={sheetLabel}>
                <SuggestInput
                    className={shared.fullWidth}
                    data-testid={`${idPrefix}-sheet`}
                    id={`${idPrefix}-sheet`}
                    onChange={onSheetChange}
                    options={sheetOptions}
                    value={sheet}
                />
            </FieldRow>
        </div>
    )
}
