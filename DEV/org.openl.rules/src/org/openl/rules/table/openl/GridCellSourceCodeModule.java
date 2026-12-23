/*
 * Created on Nov 8, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.table.openl;

import org.openl.binding.IBindingContext;
import org.openl.rules.table.ICell;
import org.openl.rules.table.IGridTable;
import org.openl.source.ITextSourceCodeModule;
import org.openl.util.StringUtils;

/**
 * @author snshor
 * @deprecated It will be removed without replacement.
 */
// The engine still parses cell expressions through this module; it has no replacement yet.
@SuppressWarnings("java:S1133")
@Deprecated(since = "5.23.10")
public class GridCellSourceCodeModule implements ITextSourceCodeModule {

    private IGridTable table;
    private String code;

    private final int row;
    private final int column;

    private String uri;
    private boolean uriRead;

    public GridCellSourceCodeModule(IGridTable table) {
        this(table, 0, 0, null);
    }

    public GridCellSourceCodeModule(IGridTable table, IBindingContext bindingContext) {
        this(table, 0, 0, bindingContext);
    }

    public GridCellSourceCodeModule(IGridTable table, int column, int row, IBindingContext bindingContext) {
        this.table = table;
        this.column = column;
        this.row = row;
        update(bindingContext);
    }

    public void update(IBindingContext bindingContext) {
        if (bindingContext != null && bindingContext.isExecutionMode()) {
            // init code with value, as table will be turned to null
            //
            initCode();
            // init uri with value, as table will be turned to null
            //
            initUri();
            this.table = null;
        }
    }

    public ICell getCell() {
        return table.getCell(column, row);
    }

    @Override
    public String getCode() {
        if (code == null) {
            initCode();
        }
        return code;
    }

    private void initCode() {
        code = table.getCell(column, row).getStringValue();

        if (code == null) {
            code = "";
        }
    }

    @Override
    public String getUri() {
        if (!uriRead) {
            initUri();
        }
        return uri;
    }

    private void initUri() {
        uri = table.getUri(column, row);
        uriRead = true;
    }

    @Override
    public String toString() {
        if (StringUtils.isNotBlank(code)) {
            return code;
        }
        return super.toString();
    }
}
