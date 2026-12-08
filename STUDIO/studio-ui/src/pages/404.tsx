import { ErrorPage } from './ErrorPage'

const NotFound = () => (
    <ErrorPage action="Home" code={404} href="">Page not found.<br />Go to the home page.</ErrorPage>
)

export default NotFound
