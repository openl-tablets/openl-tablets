package org.openl.rules.types.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import lombok.Setter;

import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.validation.properties.dimentional.TableSyntaxNodeDispatcherBuilder;
import org.openl.runtime.IRuntimeContext;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenMethod;

/**
 * Represents group of methods(rules) overloaded by dimension properties.
 */
// Kept as an open refactoring task: it needs a design change beyond this cleanup.
@SuppressWarnings("java:S1135")
// TODO: refactor invoke functionality. Use org.openl.rules.method.RulesMethodInvoker.
public class MatchingOpenMethodDispatcher extends OpenMethodDispatcher {
    private List<IOpenMethod> candidatesSorted = List.of();
    private boolean sorted;
    /** What is known of the versions, kept from the first choice of a version until a version is added. */
    // The versions never change once they are built, so the volatile reference alone publishes them safely.
    @SuppressWarnings("java:S3077")
    private volatile DispatchedVersions versions;

    @Setter
    private IOpenMethod decisionTableOpenMethod;

    public MatchingOpenMethodDispatcher() {
    }

    public MatchingOpenMethodDispatcher(IOpenMethod method, XlsModuleOpenClass xlsModuleOpenClass) {
        super(method, xlsModuleOpenClass);
    }

    /** The plan of the module that holds this dispatcher. */
    private DispatchPlan plan() {
        return getDeclaringClass().getDispatchPlan();
    }

    @Override
    public void addMethod(IOpenMethod candidate) {
        super.addMethod(candidate);
        sorted = false;
        versions = null;
    }

    // The message breaks lines with \n so it reads the same on every platform.
    @SuppressWarnings("java:S3457")
    @Override
    protected IOpenMethod findMatchingMethod(List<IOpenMethod> candidates, IRuntimeContext context) {
        var known = versions;
        if (known == null) {
            known = new DispatchedVersions(candidates, plan());
            versions = known;
        }
        var selected = known.select((IRulesRuntimeContext) context);

        return switch (selected.size()) {
            case 0 -> throw new OpenLRuntimeException(
                    "No matching methods with name '%3$s' for the context. Details: \n%1$s\nContext: %2$s".formatted(
                            toString(candidates),
                            context.toString(),
                            candidates.getFirst().getName()));
            case 1 -> selected.getFirst();
            default -> throw new OpenLRuntimeException(
                    "Ambiguous dispatch for method '%3$s'. Details: \n%1$s\nContext: %2$s".formatted(
                            toString(selected),
                            context.toString(),
                            selected.getFirst().getName()));
        };
    }

    public TableSyntaxNode getDispatcherTable() {
        if (decisionTableOpenMethod == null) {
            var moduleOpenClass = getDeclaringClass();
            var tsn = new TableSyntaxNodeDispatcherBuilder(moduleOpenClass.getRulesModuleBindingContext(),
                    moduleOpenClass,
                    this).build();
            if (tsn != null) {
                var xlsModuleNode = moduleOpenClass.getXlsMetaInfo().getXlsModuleNode();
                xlsModuleNode.getWorkbookSyntaxNodes()[0].getWorksheetSyntaxNodes()[0].addNode(tsn);
            }
        }
        if (decisionTableOpenMethod != null) {
            return (TableSyntaxNode) decisionTableOpenMethod.getInfo().getSyntaxNode();
        }
        throw new IllegalStateException("There is no dispatcher table for [%s] method.".formatted(getName()));
    }

    @Override
    public IMemberMetaInfo getInfo() {
        if (getCandidates().size() == 1) {
            return getCandidates().getFirst().getInfo();
        }
        return getDispatcherTable().getMember().getInfo();
    }

    private String toString(Collection<IOpenMethod> methods) {
        return methods.stream().map(method -> {
            ITableProperties tableProperties = PropertiesHelper.getTableProperties(method);
            return tableProperties.getAllDimensionalProperties()
                    .keySet()
                    .stream()
                    .map(name -> name + ": " + tableProperties.getPropertyValueAsString(name))
                    .collect(Collectors.joining(", ", "{", "}"));
        }).collect(Collectors.joining(",\n", "Candidates: {\n", "\n}\n"));
    }

    @Override
    public List<IOpenMethod> getCandidates() {
        if (!sorted) {
            var candidates = new ArrayList<>(super.getCandidates());
            candidates.sort(Comparator.comparing(PropertiesHelper::getTableProperties, plan().order()));
            candidatesSorted = candidates;
            sorted = true;
        }
        return candidatesSorted;
    }

}
