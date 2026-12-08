import { ErrorPage } from './ErrorPage'

const ServerError = () => (
    <ErrorPage action="Home" code={500} href="">Internal server error.<br />Try again later.</ErrorPage>
)

export default ServerError
