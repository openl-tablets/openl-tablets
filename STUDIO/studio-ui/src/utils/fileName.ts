/** The characters the server's `NameChecker` refuses in the name of a file or a folder. */
const FORBIDDEN = /[\\/:;<>?*%'[\]|"]/
const EVERY_FORBIDDEN = new RegExp(FORBIDDEN.source, 'g')

/** A name with each character the server refuses in the name of a file or a folder replaced. */
export const withoutForbidden = (name: string, replacement: string): string =>
    name.replaceAll(EVERY_FORBIDDEN, replacement)

/**
 * Whether a name can be given to a file or a folder of a project.
 *
 * The server refuses a name that holds one of the characters `\ / : ; < > ? * % ' [ ] | "`, starts with a space,
 * or ends with a space or a dot. A dialog checks the same rule as the name is typed, so the reason shows under
 * the field instead of in a notification after the request. The server still has the last word.
 */
export const isValidFileName = (name: string): boolean => !FORBIDDEN.test(name) && !name.startsWith(' ')
    && !/[ .]$/.test(name)

/** Whether a path of the project names only files and folders that can be given these names, none of them empty. */
export const isValidFilePath = (path: string): boolean =>
    path.split('/').every(name => name !== '' && isValidFileName(name))
