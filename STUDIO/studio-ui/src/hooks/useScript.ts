import { useEffect } from 'react'

/**
 * Loads the scripts the page is extended with, and takes them away with the component.
 *
 * The scripts follow the addresses given, not the list holding them: the settings are read again with each read of
 * the profile of the user, every time as a new list, and a script of the same address is not run again for it.
 */
export const useScript = (src: string | string[] | undefined) => {
    const sources = [src ?? []].flat().join('\n')
    useEffect(() => {
        const added = sources.split('\n').filter(Boolean).map(source => {
            const script = document.createElement('script')
            script.type = 'text/javascript'
            script.src = source
            script.async = true
            return document.body.appendChild(script)
        })
        return () => added.forEach(script => script.remove())
    }, [sources])
}
