package org.openl.rules.lang.xls.binding.wrapper;

import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.cmatch.ColumnMatch;
import org.openl.rules.dt.DecisionTable;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractAlgorithmSubroutineMethodWrapper;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractAlgorithmWrapper;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractColumnMatchWrapper;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractDecisionTableWrapper;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractSpreadsheetWrapper;
import org.openl.rules.lang.xls.binding.wrapper.base.AbstractTableMethodWrapper;
import org.openl.rules.method.table.TableMethod;
import org.openl.rules.tbasic.Algorithm;
import org.openl.rules.tbasic.AlgorithmSubroutineMethod;
import org.openl.types.IOpenMethod;

public final class AliasWrapperLogic {
    private AliasWrapperLogic() {
    }

    // A wrapper is the table method it wraps, and the hierarchy of the engine methods is that deep already.
    // A wrapper equals the table it wraps; the alias is that table's id property, so equal tables have equal aliases.
    @SuppressWarnings({"java:S110", "java:S2160"})
    public static IOpenMethod wrapOpenMethod(final IOpenMethod openMethod, final String aliasMethodName) {
        if (openMethod instanceof Algorithm algorithm) {
            return new AbstractAlgorithmWrapper(algorithm) {
                @Override
                public String getName() {
                    return aliasMethodName;
                }

                @Override
                public boolean isAlias() {
                    return true;
                }
            };
        }
        if (openMethod instanceof AlgorithmSubroutineMethod method) {
            return new AbstractAlgorithmSubroutineMethodWrapper(method) {
                @Override
                public String getName() {
                    return aliasMethodName;
                }

                @Override
                public boolean isAlias() {
                    return true;
                }
            };
        }
        if (openMethod instanceof DecisionTable table) {
            return new AbstractDecisionTableWrapper(table) {
                @Override
                public String getName() {
                    return aliasMethodName;
                }

                @Override
                public boolean isAlias() {
                    return true;
                }
            };
        }
        if (openMethod instanceof ColumnMatch match) {
            return new AbstractColumnMatchWrapper(match) {
                @Override
                public String getName() {
                    return aliasMethodName;
                }

                @Override
                public boolean isAlias() {
                    return true;
                }
            };
        }
        if (openMethod instanceof Spreadsheet spreadsheet) {
            return new AbstractSpreadsheetWrapper(spreadsheet) {
                @Override
                public String getName() {
                    return aliasMethodName;
                }

                @Override
                public boolean isAlias() {
                    return true;
                }
            };
        }
        if (openMethod instanceof TableMethod method) {
            return new AbstractTableMethodWrapper(method) {
                @Override
                public String getName() {
                    return aliasMethodName;
                }

                @Override
                public boolean isAlias() {
                    return true;
                }
            };
        }
        throw new IllegalStateException(
                "Unsupported method type '%s' for method wrapping with alias functionality".formatted(
                        openMethod.getClass().getTypeName()));
    }
}
