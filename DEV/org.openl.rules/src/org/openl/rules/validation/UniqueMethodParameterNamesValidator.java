package org.openl.rules.validation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openl.base.INamedThing;
import org.openl.binding.MethodUtil;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.validation.IOpenLValidator;
import org.openl.validation.ValidationResult;

public class UniqueMethodParameterNamesValidator implements IOpenLValidator {

    private static final String MSG_FOR_NAMES = "Method '%s' conflicts with another method '%s', because of parameter names are different.";

    private record MethodPair(IOpenMethod methodA, IOpenMethod methodB) {
    }

    @Override
    public ValidationResult validate(IOpenClass openClass) {
        var messages = new LinkedHashSet<OpenLMessage>();
        for (IOpenMethod method : openClass.getMethods()) {
            if (method instanceof OpenMethodDispatcher openMethodDispatcher) {
                List<IOpenMethod> candidates = openMethodDispatcher.getCandidates();
                var parameterCount = candidates.getFirst().getSignature().getNumberOfParameters();
                var methodsByName = getMethodsByParameterName(candidates, parameterCount);
                for (var methodPair : buildMethodPairs(methodsByName)) {
                    addWarnForMethods(methodPair.methodA(), methodPair.methodB(), messages, MSG_FOR_NAMES);
                }
            }
        }
        return ValidationUtils.withMessages(messages);
    }

    /**
     * Collects, for each parameter position, the first candidate that gives each parameter name.
     */
    private static List<Map<String, IOpenMethod>> getMethodsByParameterName(List<IOpenMethod> candidates,
                                                                          int parameterCount) {
        var methodsByName = new ArrayList<Map<String, IOpenMethod>>(parameterCount);
        for (var i = 0; i < parameterCount; i++) {
            methodsByName.add(new LinkedHashMap<>());
        }
        for (IOpenMethod candidate : candidates) {
            var signature = candidate.getSignature();
            for (var j = 0; j < parameterCount; j++) {
                var name = signature.getParameterName(j);
                if (name != null) {
                    methodsByName.get(j).putIfAbsent(name, candidate);
                }
            }
        }
        return methodsByName;
    }

    private static Set<MethodPair> buildMethodPairs(List<Map<String, IOpenMethod>> methodsByName) {
        var methodPairs = new LinkedHashSet<MethodPair>();
        for (var methods : methodsByName) {
            var conflictMethods = List.copyOf(methods.values());
            for (var j = 0; j < conflictMethods.size() - 1; j++) {
                for (var k = j + 1; k < conflictMethods.size(); k++) {
                    methodPairs.add(new MethodPair(conflictMethods.get(j), conflictMethods.get(k)));
                }
            }
        }
        return methodPairs;
    }

    private void addWarnForMethods(IOpenMethod methodA,
                                   IOpenMethod methodB,
                                   Collection<OpenLMessage> messages,
                                   String message) {
        var syntaxNodeA = ((IMemberMetaInfo) methodA).getSyntaxNode();
        var syntaxNodeB = ((IMemberMetaInfo) methodB).getSyntaxNode();
        String signA = MethodUtil.printSignature(methodA, INamedThing.REGULAR);
        String signB = MethodUtil.printSignature(methodB, INamedThing.REGULAR);
        var messageA = message.formatted(signA, signB);
        var messageB = message.formatted(signB, signA);
        if (syntaxNodeA instanceof TableSyntaxNode) {
            messages.add(OpenLMessagesUtils.newWarnMessage(messageA, syntaxNodeA));
        }
        if (syntaxNodeB instanceof TableSyntaxNode) {
            messages.add(OpenLMessagesUtils.newWarnMessage(messageB, syntaxNodeB));
        }
    }
}
