import { useEffect } from 'react'

/** Loads the scripts the page is extended with, and takes them away with the component. */
export const useScript = (src: string | string[] | undefined) => {
    useEffect(() => {
        const added = [src ?? []].flat().map(source => {
            const script = document.createElement('script')
            script.type = 'text/javascript'
            script.src = source
            script.async = true
            return document.body.appendChild(script)
        })
        return () => added.forEach(script => script.remove())
    }, [src])
}
