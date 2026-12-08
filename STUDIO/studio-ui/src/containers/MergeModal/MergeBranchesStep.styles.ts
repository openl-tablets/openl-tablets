import { createStyles } from 'antd-style'
import { WIDTH_OF_FORM_LABEL_MODAL } from '../../constants'

export const useStyles = createStyles(({ css, token }) => ({
    form: css`
        .ant-form-item-row {
            flex-wrap: nowrap;
        }

        .ant-form-item-label {
            flex: 0 0 ${WIDTH_OF_FORM_LABEL_MODAL};
            max-width: ${WIDTH_OF_FORM_LABEL_MODAL};
        }

        .ant-form-item-control {
            flex: 1 1 0;
            min-width: 0;
        }
    `,
    branchField: css`
        display: flex;
        flex-direction: column;
        gap: ${token.marginXS}px;
        width: 100%;
        min-width: 0;
    `,
}))
