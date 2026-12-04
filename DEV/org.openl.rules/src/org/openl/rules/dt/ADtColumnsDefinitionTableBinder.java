package org.openl.rules.dt;

import static org.openl.util.TableNameChecker.NAME_ERROR_MESSAGE;

import org.openl.OpenL;
import org.openl.binding.IMemberBoundNode;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.data.DataNodeBinder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.meta.DtColumnsDefinitionMetaInfoReader;
import org.openl.util.TableNameChecker;

public abstract class ADtColumnsDefinitionTableBinder extends DataNodeBinder {

    final String tableNamePrefix;

    protected ADtColumnsDefinitionTableBinder(String tableNamePrefix) {
        if (tableNamePrefix == null) {
            throw new NullPointerException();
        }
        this.tableNamePrefix = tableNamePrefix;
    }

    /** Writes the definitions of the table into the module as it binds them: not bound alone. */
    @Override
    public boolean bindsAlone() {
        return false;
    }

    @Override
    public IMemberBoundNode preBind(TableSyntaxNode tsn,
                                    OpenL openl,
                                    RulesModuleBindingContext bindingContext,
                                    XlsModuleOpenClass module) throws Exception {

        var aDtColumnsDefinitionTableBoundNode = makeNode(tsn, module, openl);

        var in = parseTableName(tsn);
        String tableName;
        if (in != null) {
            tableName = in.getIdentifier();
            if (TableNameChecker.isInvalidJavaIdentifier(tableName)) {
                var formattedPrefix = tableNamePrefix.substring(0, tableNamePrefix.length() - 2);
                var message = NAME_ERROR_MESSAGE.formatted(formattedPrefix + " table", tableName);
                bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(message, in));
            }
            aDtColumnsDefinitionTableBoundNode.setTableName(tableName);
        }

        tsn.setMetaInfoReader(new DtColumnsDefinitionMetaInfoReader(aDtColumnsDefinitionTableBoundNode));

        aDtColumnsDefinitionTableBoundNode.preBind(module, bindingContext);

        return aDtColumnsDefinitionTableBoundNode;
    }

    protected abstract ADtColumnsDefinitionTableBoundNode makeNode(TableSyntaxNode tsn,
                                                                   XlsModuleOpenClass module,
                                                                   OpenL openl);
}
