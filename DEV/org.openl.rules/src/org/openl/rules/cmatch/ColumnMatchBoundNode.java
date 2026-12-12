package org.openl.rules.cmatch;

import org.jspecify.annotations.Nullable;

import org.openl.OpenL;
import org.openl.binding.BindingDependencies;
import org.openl.binding.IBindingContext;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.binding.AMethodBasedNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.method.ExecutableRulesMethod;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.SubTextSourceCodeModule;
import org.openl.types.IOpenMethodHeader;

public class ColumnMatchBoundNode extends AMethodBasedNode {
    private final @Nullable SubTextSourceCodeModule nameOfAlgorithm;

    public ColumnMatchBoundNode(TableSyntaxNode tsn,
                                OpenL openl,
                                IOpenMethodHeader header,
                                ModuleOpenClass module,
                                @Nullable SubTextSourceCodeModule nameOfAlgorithm) {
        super(tsn, openl, header, module);

        this.nameOfAlgorithm = nameOfAlgorithm;
    }

    @Override
    protected ExecutableRulesMethod createMethodShell() {
        return new ColumnMatch(getHeader(), this);
    }

    @Override
    public void finalizeBind(IBindingContext cxt) throws Exception {
        super.finalizeBind(cxt);
        var builder = new ColumnMatchBuilder(cxt, getColumnMatch(), getTableSyntaxNode());
        var tableBody = getTableSyntaxNode().getTableBody();
        builder.build(tableBody);
        if (tableBody != null) {
            getTableSyntaxNode().getSubTables().put(IXlsTableNames.VIEW_BUSINESS, tableBody.getRows(1));
        }
    }

    @Override
    public int getSignatureStartIndex() {
        return nameOfAlgorithm == null
                ? super.getSignatureStartIndex()
                : (nameOfAlgorithm.getStartPosition() + nameOfAlgorithm.getCode().length() + 1);
    }

    public @Nullable IOpenSourceCodeModule getAlgorithm() {
        return nameOfAlgorithm;
    }

    public ColumnMatch getColumnMatch() {
        return (ColumnMatch) getMethod();
    }

    @Override
    public void updateDependency(BindingDependencies dependencies) {
        // seems column match can`t call other methods in its body.
    }
}
