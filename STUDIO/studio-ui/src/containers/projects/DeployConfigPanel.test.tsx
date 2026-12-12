import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { notification } from 'antd'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PUBLISHER_TYPES } from '../../services/rulesDeploy'
import { DeployConfigPanel } from './DeployConfigPanel'
import { getFileText, rootFileExists, writeRootFile } from '../../services/files'
import { getProjectMigration, migrateProject } from '../../services/migration'
import { forgetWorkspaceReads } from '../../services/keptReads'
import { EmptyError } from '../../services/apiCall'

vi.mock('./CodeEditor', () => ({
    CodeEditor: ({ value, readOnly, onChange }: { value: string, readOnly?: boolean, onChange?: (value: string) => void }) => (
        <textarea data-testid="deploy-xml" onChange={e => onChange?.(e.target.value)} readOnly={readOnly} value={value} />
    ),
}))

vi.mock('../../services/files', () => ({
    getFileText: vi.fn(),
    rootFileExists: vi.fn(),
    writeRootFile: vi.fn(),
}))

vi.mock('../../services/migration', () => ({
    EMPTY_MIGRATION: {
        rulesXml: { movableRootModules: [], migratable: false },
        rulesDeploy: { migratable: false },
    },
    getProjectMigration: vi.fn().mockResolvedValue({
        rulesXml: { movableRootModules: [], migratable: false },
        rulesDeploy: { migratable: false },
    }),
    migrateProject: vi.fn().mockResolvedValue(undefined),
}))

vi.mock('react-i18next', () => {
    const t = (key: string) => key
    return { useTranslation: () => ({ t }) }
})

vi.mock('../../components/FieldRow', () => ({
    FieldRow: ({ label, children }: Record<string, unknown>) => <div><label>{label as never}</label>{children as never}</div>,
}))

vi.mock('antd', () => {
    const Form = ({ children, ...rest }: Record<string, unknown>) => {
        const { layout, ...dom } = rest
        void layout
        return <form {...dom}>{children as never}</form>
    }
    Form.Item = ({ children, label }: Record<string, unknown>) => <div><label>{label as never}</label>{children as never}</div>
    const Input = ({ onChange, ...rest }: Record<string, unknown>) => <input onChange={onChange as never} {...rest} />
    const Switch = ({ checked, onChange, ...rest }: Record<string, unknown>) => {
        const { children, ...dom } = rest
        void children
        return <input checked={checked as boolean} onChange={e => (onChange as (v: boolean) => void)(e.target.checked)} role="switch" type="checkbox" {...dom} />
    }
    // The mode and the options say what the field takes, so a test can read them off the rendered input.
    const Select = ({ value, onChange, ...rest }: Record<string, unknown>) => {
        const { options, mode, placeholder, ...dom } = rest
        void placeholder
        return (
            <input
                {...dom}
                data-mode={mode as string}
                data-offers={(options as { value: string }[]).map(option => option.value).join(',')}
                data-value={(value as string[]).join(',')}
                onChange={e => (onChange as (v: string[]) => void)(e.target.value ? e.target.value.split(',') : [])}
            />
        )
    }
    const Button = ({ children, onClick, ...rest }: Record<string, unknown>) => {
        const { loading, type, ...dom } = rest
        void loading; void type
        return <button onClick={onClick as never} type="button" {...dom}>{children as never}</button>
    }
    const Alert = ({ title, ...rest }: Record<string, unknown>) => {
        const { showIcon, type, ...dom } = rest
        void showIcon; void type
        return <div {...dom}>{title as never}</div>
    }
    const Skeleton = () => <div>loading</div>
    const Space = ({ children }: Record<string, unknown>) => <div>{children as never}</div>
    const Tag = ({ children }: Record<string, unknown>) => <span>{children as never}</span>
    const Tooltip = ({ children }: Record<string, unknown>) => <>{children as never}</>
    const notification = { error: vi.fn(), success: vi.fn() }
    const App = { useApp: () => ({ notification }) }
    return { Alert, App, Button, Form, Input, Select, Skeleton, Space, Switch, Tag, Tooltip, notification }
})

vi.mock('antd-style', () => ({
    createStyles: () => () => ({
        styles: new Proxy({}, { get: (_t, name) => String(name) }),
        cx: (...args: unknown[]) => args.filter(Boolean).join(' '),
    }),
}))

vi.mock('@ant-design/icons', () => ({
    EditOutlined: () => <span>edit</span>,
    CheckOutlined: () => <span>check</span>,
    CloseOutlined: () => <span>close</span>,
    ThunderboltOutlined: () => <span>migrate</span>,
}))

/** The panel under test — a reload rerenders this same element with a bumped token. */
const panel = (canWrite = true, onSaved: () => void = vi.fn(), reloadToken = 0) => (
    <DeployConfigPanel canWrite={canWrite} onSaved={onSaved} projectId="p1" reloadToken={reloadToken} />
)

async function renderPanel(canWrite = true, onSaved = vi.fn()) {
    const result = render(panel(canWrite, onSaved))
    await waitFor(() => expect(screen.queryByText('loading')).not.toBeInTheDocument())
    return result
}

/** Rerenders the panel with a bumped reload token, as a change ping does, and lets the read run. */
const reload = async (result: ReturnType<typeof render>) => {
    await act(async () => {
        result.rerender(panel(true, vi.fn(), 1))
        await new Promise(resolve => setTimeout(resolve, 0))
    })
}

const SVC_XML = '<rules-deploy><serviceName>svc</serviceName></rules-deploy>'

/** Opens the edit and types a service name into it. */
const editServiceName = async (name: string) => {
    await userEvent.click(screen.getByTestId('deploy-config-edit'))
    await userEvent.clear(screen.getByTestId('deploy-service-name'))
    await userEvent.type(screen.getByTestId('deploy-service-name'), name)
}

describe('DeployConfigPanel', () => {
    beforeEach(() => {
        // What one test read must not answer the next one.
        forgetWorkspaceReads()
        vi.clearAllMocks()
        vi.mocked(writeRootFile).mockResolvedValue()
        vi.mocked(rootFileExists).mockResolvedValue(true)
        // clearAllMocks keeps mockResolvedValue implementations, so reset the migration flag each test.
        vi.mocked(getProjectMigration).mockResolvedValue({
            rulesXml: { movableRootModules: [], migratable: false, newModules: [] },
            rulesDeploy: { migratable: false },
        })
    })

    it('reads the parsed descriptor as plain values, not as fields, by default', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</serviceName></rules-deploy>')
        await renderPanel()

        await waitFor(() => expect(screen.getByTestId('deploy-service-name')).toHaveTextContent('svc'))
        // No inputs before the user asks to edit; the runtime-context toggle reads disabled.
        expect(screen.getByTestId('deploy-service-name').tagName).toBe('SPAN')
        expect(screen.getByTestId('deploy-runtime-context')).toBeDisabled()
        // The Edit button is the only way in; Save appears only in the editing view.
        expect(screen.getByTestId('deploy-config-edit')).toBeInTheDocument()
        expect(screen.queryByTestId('deploy-config-save')).toBeNull()
    })

    it('turns the values into fields when the user clicks Edit, and back on cancel', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</serviceName></rules-deploy>')
        await renderPanel()
        await waitFor(() => expect(screen.getByTestId('deploy-service-name')).toHaveTextContent('svc'))

        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        expect(screen.getByTestId<HTMLInputElement>('deploy-service-name').value).toBe('svc')

        await userEvent.clear(screen.getByTestId('deploy-service-name'))
        await userEvent.type(screen.getByTestId('deploy-service-name'), 'changed')
        await userEvent.click(screen.getByTestId('deploy-config-cancel'))

        // Cancel discards the edit and returns to the read view of the saved value.
        expect(screen.getByTestId('deploy-service-name')).toHaveTextContent('svc')
        expect(writeRootFile).not.toHaveBeenCalled()
    })

    it('offers the publishers the engine understands, and takes no others', async () => {
        vi.mocked(getFileText).mockResolvedValue(SVC_XML)
        await renderPanel()
        await waitFor(() => expect(screen.getByTestId('deploy-service-name')).toHaveTextContent('svc'))

        await userEvent.click(screen.getByTestId('deploy-config-edit'))

        // A publisher the deployment engine does not know is dropped when the descriptor is read back, so
        // the field is chosen from rather than written into.
        const publishers = screen.getByTestId('deploy-publishers')
        expect(publishers).toHaveAttribute('data-offers', PUBLISHER_TYPES.join(','))
        expect(publishers).toHaveAttribute('data-mode', 'multiple')
    })

    it('keeps a publisher the descriptor already names, whether or not the engine still knows it', async () => {
        // A descriptor written before a publisher was retired still names it. Dropping it on open would
        // edit the file behind the reader, so the panel hands the field every publisher the file names,
        // known or not; the field keeps a value its options do not hold, and offers it for removal.
        vi.mocked(getFileText).mockResolvedValue(
            '<rules-deploy><publishers><publisher>RESTFUL</publisher><publisher>WEBSERVICE</publisher></publishers></rules-deploy>')
        await renderPanel()
        await waitFor(() => expect(screen.getByTestId('deploy-publishers')).toHaveTextContent('RESTFUL'))

        await userEvent.click(screen.getByTestId('deploy-config-edit'))

        expect(screen.getByTestId('deploy-publishers')).toHaveAttribute('data-value', 'RESTFUL,WEBSERVICE')
    })

    it('keeps an edit under way when the project is read again', async () => {
        vi.mocked(getFileText).mockResolvedValue(SVC_XML)
        const result = await renderPanel()
        await editServiceName('typed')

        // A change elsewhere in the project pings the page, which re-reads the descriptor underneath.
        await reload(result)

        // The fields never gave way to a skeleton, and they still hold what was typed into them.
        expect(screen.getByTestId('deploy-config-save')).toBeInTheDocument()
        expect(screen.getByTestId<HTMLInputElement>('deploy-service-name').value).toBe('typed')
    })

    it('keeps the way out of an edit when a reload cannot read the descriptor', async () => {
        vi.mocked(getFileText).mockResolvedValue(SVC_XML)
        const result = await renderPanel()
        await editServiceName('typed')

        vi.mocked(rootFileExists).mockRejectedValueOnce(new Error('offline'))
        await reload(result)

        // The read failed, but the form it failed under keeps its fields and the buttons that end it.
        expect(screen.getByTestId('deploy-config-save')).toBeInTheDocument()
        expect(screen.getByTestId('deploy-config-cancel')).toBeInTheDocument()
        expect(screen.getByTestId<HTMLInputElement>('deploy-service-name').value).toBe('typed')
    })

    it('creates a missing descriptor even when a reload could not read it', async () => {
        vi.mocked(rootFileExists).mockResolvedValue(false)
        const result = await renderPanel()
        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        await userEvent.type(screen.getByTestId('deploy-service-name'), 'brand-new')

        // The reload fails, so the panel stops saying the descriptor is missing — but missing it stays.
        vi.mocked(rootFileExists).mockRejectedValueOnce(new Error('offline'))
        await reload(result)

        await userEvent.click(screen.getByTestId('deploy-config-save'))

        // Written as the file the project does not have yet: an overwrite would have nothing to write to.
        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())
        expect(vi.mocked(writeRootFile).mock.calls.at(-1)![3]).toBe('create')
    })

    it('keeps what a save wrote when a read from before it answers afterwards', async () => {
        vi.mocked(getFileText).mockResolvedValue(SVC_XML)
        const result = await renderPanel()
        await editServiceName('saved')

        // A reload starts while the edit is open, and its read of the descriptor hangs.
        let deployXml!: (xml: string) => void
        vi.mocked(getFileText).mockReturnValueOnce(new Promise<string>(resolve => { deployXml = resolve }))
        await reload(result)

        await userEvent.click(screen.getByTestId('deploy-config-save'))
        await waitFor(() => expect(writeRootFile).toHaveBeenCalled())

        // The read finally answers with the descriptor as it was before the save.
        await act(async () => {
            deployXml(SVC_XML)
            await new Promise(resolve => setTimeout(resolve, 0))
        })

        // The save is the newer word on the file, so what it wrote is what the read view shows.
        expect(screen.getByTestId('deploy-service-name')).toHaveTextContent('saved')
    })

    it('shows the raw XML read-only until the edit starts', async () => {
        vi.mocked(getFileText).mockResolvedValue(
            '<rules-deploy><configuration><foo/></configuration></rules-deploy>')
        await renderPanel()

        expect(screen.getByTestId('deploy-xml')).toHaveAttribute('readOnly')
        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        expect(screen.getByTestId('deploy-xml')).not.toHaveAttribute('readOnly')
    })

    it('writes the edited configuration XML on save', async () => {
        vi.mocked(getFileText).mockResolvedValue(
            '<rules-deploy><configuration><foo/></configuration></rules-deploy>')
        await renderPanel()

        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        await userEvent.clear(screen.getByTestId('deploy-xml'))
        await userEvent.type(screen.getByTestId('deploy-xml'), '<bar>1</bar>')
        await userEvent.click(screen.getByTestId('deploy-config-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalledTimes(1))
        const xml = vi.mocked(writeRootFile).mock.calls[0]![2]
        expect(xml).toContain('<bar>1</bar>')
        expect(xml).not.toContain('<foo/>')
    })

    it('leaves an expired session to the sign-in prompt instead of a toast', async () => {
        vi.mocked(getFileText).mockResolvedValue(SVC_XML)
        vi.mocked(writeRootFile).mockRejectedValue(new EmptyError())
        await renderPanel()

        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        await userEvent.click(screen.getByTestId('deploy-config-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalledTimes(1))
        await waitFor(() => expect(screen.getByTestId('deploy-config-save')).not.toBeDisabled())
        expect(notification.error).not.toHaveBeenCalled()
        expect(screen.getByTestId('deploy-config-save')).toBeInTheDocument()
    })

    it('keeps the edit open and writes nothing when the configuration is not well-formed XML', async () => {
        vi.mocked(getFileText).mockResolvedValue(SVC_XML)
        await renderPanel()

        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        await userEvent.type(screen.getByTestId('deploy-xml'), '<bar>')
        await userEvent.click(screen.getByTestId('deploy-config-save'))

        await waitFor(() => expect(notification.error).toHaveBeenCalledWith(
            expect.objectContaining({ title: 'browser.deploy_config.save_failed' })))
        expect(writeRootFile).not.toHaveBeenCalled()
        expect(screen.getByTestId('deploy-config-save')).toBeInTheDocument()
    })

    it('tells a reader who may not write that there is no file, without asking for one', async () => {
        vi.mocked(rootFileExists).mockResolvedValue(false)
        await renderPanel(false)

        expect(screen.getByTestId('deploy-config-missing')).toHaveTextContent('browser.deploy_config.none_read_only')
        expect(screen.queryByTestId('deploy-config-edit')).not.toBeInTheDocument()
    })

    it('shows a hint and creates the file on save when missing', async () => {
        const onSaved = vi.fn()
        vi.mocked(rootFileExists).mockResolvedValue(false)
        await renderPanel(true, onSaved)

        expect(screen.getByTestId('deploy-config-missing')).toBeInTheDocument()
        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        await userEvent.type(screen.getByTestId('deploy-service-name'), 'brand-new')
        await userEvent.click(screen.getByTestId('deploy-config-save'))

        // A missing descriptor is created — writeRootFile is told the file does not exist yet.
        await waitFor(() => expect(writeRootFile).toHaveBeenCalledTimes(1))
        const [projectId, name, xml, exists] = vi.mocked(writeRootFile).mock.calls[0]!
        expect(projectId).toBe('p1')
        expect(name).toBe('rules-deploy.xml')
        expect(xml).toContain('<serviceName>brand-new</serviceName>')
        expect(exists).toBe('create')
        expect(onSaved).toHaveBeenCalledTimes(1)
    })

    it('notifies the parent after updating an existing descriptor', async () => {
        const onSaved = vi.fn()
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</serviceName></rules-deploy>')
        await renderPanel(true, onSaved)

        await waitFor(() => expect(screen.getByTestId('deploy-service-name')).toHaveTextContent('svc'))
        await userEvent.click(screen.getByTestId('deploy-config-edit'))
        await userEvent.clear(screen.getByTestId('deploy-service-name'))
        await userEvent.type(screen.getByTestId('deploy-service-name'), 'updated')
        await userEvent.click(screen.getByTestId('deploy-config-save'))

        await waitFor(() => expect(writeRootFile).toHaveBeenCalledWith(
            'p1',
            'rules-deploy.xml',
            expect.stringContaining('<serviceName>updated</serviceName>'),
            'overwrite'
        ))
        expect(onSaved).toHaveBeenCalledTimes(1)
    })

    it('hides the save button without write access', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy/>')
        await renderPanel(false)

        expect(screen.queryByTestId('deploy-config-save')).toBeNull()
        expect(screen.queryByTestId('deploy-config-edit')).toBeNull()
    })

    it('surfaces a load error', async () => {
        vi.mocked(rootFileExists).mockRejectedValue(new Error('Failed to list files'))
        await renderPanel()

        expect(screen.getByTestId('deploy-config-error')).toBeInTheDocument()
    })

    it('does not render or save a malformed descriptor', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</rules-deploy>')
        await renderPanel()

        expect(screen.getByTestId('deploy-config-invalid')).toBeInTheDocument()
        expect(screen.queryByTestId('deploy-config')).toBeNull()
        expect(writeRootFile).not.toHaveBeenCalled()
    })

    it('offers a migrate when rules-deploy.xml can be rewritten, and posts it with the scope', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</serviceName></rules-deploy>')
        vi.mocked(getProjectMigration).mockResolvedValue({
            rulesXml: { movableRootModules: [], migratable: false, newModules: [] },
            rulesDeploy: { migratable: true },
        })
        await renderPanel()

        await userEvent.click(await screen.findByTestId('deploy-migrate'))

        await waitFor(() => expect(migrateProject).toHaveBeenCalledWith('p1', 'rulesDeploy'))
    })

    it('disables the edit button while a migrate is in flight', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</serviceName></rules-deploy>')
        vi.mocked(getProjectMigration).mockResolvedValue({
            rulesXml: { movableRootModules: [], migratable: false, newModules: [] },
            rulesDeploy: { migratable: true },
        })
        let resolveMigrate!: () => void
        vi.mocked(migrateProject).mockReturnValueOnce(new Promise(resolve => { resolveMigrate = () => resolve(undefined) }))
        await renderPanel()

        await userEvent.click(await screen.findByTestId('deploy-migrate'))

        // While the migrate write is still in flight, editing the same rules-deploy.xml must be blocked.
        await waitFor(() => expect(screen.getByTestId('deploy-config-edit')).toBeDisabled())

        await act(async () => {
            resolveMigrate()
            await Promise.resolve()
        })
    })

    it('offers no migrate when rules-deploy.xml is already minimal', async () => {
        vi.mocked(getFileText).mockResolvedValue('<rules-deploy><serviceName>svc</serviceName></rules-deploy>')
        await renderPanel()

        await screen.findByTestId('deploy-config')
        expect(screen.queryByTestId('deploy-migrate')).toBeNull()
    })
})
