import { ErrorPage } from './ErrorPage'

const Forbidden = () => (
    <ErrorPage action="Log out" code={403} href="logout">Access denied.<br />Log out and use other credentials.</ErrorPage>
)

export default Forbidden
