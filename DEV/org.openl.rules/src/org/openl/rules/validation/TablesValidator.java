package org.openl.rules.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import org.openl.message.OpenLMessage;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.validation.properties.dimentional.DispatcherTablesBuilder;
import org.openl.types.IOpenClass;
import org.openl.validation.IOpenLValidator;
import org.openl.validation.ValidationManager;
import org.openl.validation.ValidationResult;

/**
 * A validator that checks the tables of a compiled module and of every module it depends on.
 *
 * <p>The tables the engine builds, such as the dispatcher tables, are not checked. A class that is not a module of
 * rules has no tables, so its validation succeeds with no message.
 */
public abstract class TablesValidator implements IOpenLValidator {

    /**
     * Joins validators into one that collects the tables of a module once and gives them to each of the validators.
     *
     * <p>The validators run in the given order, and their messages come in that order, as if each validator were
     * registered on its own. A validator that fails does not stop the others: its failure is reported as an error
     * message that names it.
     *
     * @param validators the validators to run on the same tables
     * @return the validator that runs all of them
     */
    public static IOpenLValidator together(TablesValidator... validators) {
        var joined = List.of(validators);
        return new TablesValidator() {
            @Override
            public ValidationResult validateTables(TableSyntaxNode[] tableSyntaxNodes, IOpenClass openClass) {
                var messages = new ArrayList<OpenLMessage>();
                for (var validator : joined) {
                    messages.addAll(validateSafely(validator, tableSyntaxNodes, openClass).getMessages());
                }
                return ValidationUtils.withMessages(messages);
            }
        };
    }

    private static ValidationResult validateSafely(TablesValidator validator,
                                                   TableSyntaxNode[] tableSyntaxNodes,
                                                   IOpenClass openClass) {
        try {
            return validator.validateTables(tableSyntaxNodes, openClass);
        } catch (Exception e) {
            return ValidationManager.failureOf(validator, e);
        }
    }

    /** The tables of the module and of every module it depends on, the tables the engine builds left out. */
    private static TableSyntaxNode[] findAllTableSyntaxNodes(IOpenClass openClass) {
        var tableSyntaxNodes = new HashSet<TableSyntaxNode>();
        for (var module : ValidationUtils.modulesOf(openClass)) {
            var xlsMetaInfo = module.getXlsMetaInfo();
            if (xlsMetaInfo != null) {
                for (TableSyntaxNode tableSyntaxNode : xlsMetaInfo.getXlsModuleNode().getXlsTableSyntaxNodes()) {
                    if (!DispatcherTablesBuilder.isDispatcherTable(tableSyntaxNode)) {
                        tableSyntaxNodes.add(tableSyntaxNode);
                    }
                }
            }
        }
        return tableSyntaxNodes.toArray(TableSyntaxNode.EMPTY_ARRAY);
    }

    @Override
    public ValidationResult validate(IOpenClass openClass) {

        if (openClass instanceof XlsModuleOpenClass) {
            return validateTables(findAllTableSyntaxNodes(openClass), openClass);
        }

        // Skip validation if passed open class is not instance of
        // XlsModuleOpenClass.
        //
        return ValidationUtils.validationSuccess();
    }

    /**
     * Checks the tables of a compiled module.
     *
     * <p>The tables come in no particular order. Validators that run {@linkplain #together(TablesValidator...)
     * together} get the same array, so a validator must not change it.
     *
     * @param tableSyntaxNodes the tables of the module and of every module it depends on
     * @param openClass        the compiled module
     * @return the messages about the tables
     */
    public abstract ValidationResult validateTables(TableSyntaxNode[] tableSyntaxNodes, IOpenClass openClass);
}
