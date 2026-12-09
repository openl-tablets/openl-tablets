package org.openl.binding.impl;

import java.util.Collection;
import java.util.Optional;
import java.util.regex.Pattern;

import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.impl.module.ArrayOpenField;
import org.openl.binding.impl.module.ModuleSpecificOpenField;
import org.openl.binding.impl.module.ModuleSpecificType;
import org.openl.binding.impl.module.WrapModuleSpecificTypes;
import org.openl.exception.OpenlNotCheckedException;
import org.openl.message.OpenLMessagesUtils;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.impl.ISyntaxConstants;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.StaticOpenClass;
import org.openl.types.impl.OpenFieldDelegator;
import org.openl.types.java.JavaOpenClass;

/**
 * @author Yury Molchan
 */
public class IdentifierBinder extends ANodeBinder {

    private static final Pattern WHITESPACE = Pattern.compile("\\s");

    protected FieldBoundNode bindAsOpenField(ISyntaxNode node, boolean strictMatch, IBindingContext bindingContext) {
        var fieldName = node.getText();

        // According to "6.4.2. Obscuring" of Java Language Specification:
        // A simple name may occur in contexts where it may potentially be interpreted as the name of a variable,
        // a type, or a package. In these situations, the rules of §6.5 specify that a variable will be chosen
        // in preference to a type, and that a type will be chosen in preference to a package.
        // See http://docs.oracle.com/javase/specs/jls/se8/html/jls-6.html#jls-6.4.2 for details
        // Implementation below tries to follow that specification.

        IOpenField field;
        try {
            field = bindingContext.findVar(ISyntaxConstants.THIS_NAMESPACE, fieldName, strictMatch);
        } catch (AmbiguousFieldException ex) {
            field = selectFieldFromAmbiguous(ex, node, bindingContext);
        }
        if (field != null) {
            return new FieldBoundNode(node, field);
        }
        return null;
    }

    protected TypeBoundNode bindAsType(ISyntaxNode node, IBindingContext bindingContext) {
        var typeName = node.getText();
        var type = bindingContext.findType(typeName);
        if (type != null) {
            type = type.toStaticClass();
            BindHelper.checkOnDeprecation(node, bindingContext, type);
            return new TypeBoundNode(node, type);
        }
        return null;
    }

    @Override
    public IBoundNode bind(ISyntaxNode node, IBindingContext bindingContext) throws Exception {
        var strictMatchBoundNode = bindAsOpenField(node, true, bindingContext);
        if (strictMatchBoundNode != null) {
            return strictMatchBoundNode;
        }

        var typeBoundNode = bindAsType(node, bindingContext);
        if (typeBoundNode != null) {
            return typeBoundNode;
        }
        var nonStrictMatchBoundNode = bindAsOpenField(node, false, bindingContext);
        if (nonStrictMatchBoundNode != null) {
            if (!node.getText().equals(withoutSpaces(nonStrictMatchBoundNode.getFieldName()))) {
                bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(
                        "Case insensitive matching to '%s'.".formatted(nonStrictMatchBoundNode.getFieldName()),
                        node));
            }
            return nonStrictMatchBoundNode;
        }
        throw new OpenlNotCheckedException("Identifier '%s' is not found.".formatted(node.getText()));
    }

    @Override
    public IBoundNode bindTarget(ISyntaxNode node, IBindingContext bindingContext, IBoundNode target) {
        var fieldName = node.getText();
        var type = target.getType();
        var dims = 0;
        while (type.isArray() && !"length".equals(fieldName)) { // special case for arr[].length
            dims++;
            type = type.getComponentClass();
        }
        var field = findField(node, bindingContext, target, type, fieldName);

        if (field == null) {
            throw new OpenlNotCheckedException("%s '%s' is not found in type '%s'.".formatted(
                    type.isStatic() ? "Static field" : "Field",
                    fieldName,
                    type instanceof StaticOpenClass soc ? soc.getDelegate().getName() : type.getName()));
        }

        field = toModuleSpecificField(field, type, bindingContext);

        if (target.isStaticTarget() != field.isStatic()) {

            if (field.isStatic()) {
                if (!(field instanceof JavaOpenClass.JavaClassClassField)) {
                    BindHelper.processWarn(
                            "Accessing to static field '%s' from non-static object of type '%s'.".formatted(
                                    field.getName(),
                                    target.getType().getName()),
                            node,
                            bindingContext);
                }
            } else {
                return makeErrorNode("Accessing to non-static field '%s' of static type '%s'.".formatted(
                        field.getName(),
                        target.getType().getName()), node, bindingContext);
            }
        }

        BindHelper.checkOnDeprecation(node, bindingContext, field);
        return new FieldBoundNode(node, field, target, dims);
    }

    /**
     * Finds a static field of a static target, or a field of an object target.
     *
     * <p>An object field is matched case insensitively unless its type allows only strict field matching. Such a
     * match adds a warning to the binding context.
     */
    private IOpenField findField(ISyntaxNode node,
                                 IBindingContext bindingContext,
                                 IBoundNode target,
                                 IOpenClass type,
                                 String fieldName) {
        IOpenField field;
        var strictMatch = isStrictMatch(node);
        if (target.isStaticTarget()) {
            field = type.getStaticField(fieldName, strictMatch);
        } else {
            if (!isAllowOnlyStrictFieldMatch(type)) {
                // disable strict match for all types to save backward compatibility with old client projects, except
                // new types annotated with @AllowOnlyStrictFieldMatchType
                strictMatch = false;
            }
            field = type.getField(fieldName, strictMatch);
            if (field != null && !fieldName.equals(withoutSpaces(field.getName()))) {
                bindingContext.addMessage(OpenLMessagesUtils
                        .newWarnMessage("Case insensitive matching to '%s'.".formatted(field.getName()), node));
            }
        }
        return field;
    }

    /**
     * Retypes a field of a module specific type to the type with the same name found in the binding context.
     */
    private static IOpenField toModuleSpecificField(IOpenField field, IOpenClass type, IBindingContext bindingContext) {
        var t = field.getType();
        var dim = 0;
        while (t.isArray()) {
            t = t.getComponentClass();
            dim++;
        }

        if (type instanceof WrapModuleSpecificTypes && t instanceof ModuleSpecificType) {
            var newType = bindingContext.findType(t.getName());
            if (newType != null) {
                if (dim > 0) {
                    newType = newType.getArrayType(dim);
                }
                return new ModuleSpecificOpenField(field, newType);
            }
        }
        return field;
    }

    private IOpenField selectFieldFromAmbiguous(AmbiguousFieldException ex,
                                                ISyntaxNode node,
                                                IBindingContext bindingContext) {
        Collection<IOpenField> matchingFields = ex.getMatchingFields();
        if (matchingFields.stream().allMatch(OpenFieldDelegator.class::isInstance)) {
            var arraysCount = matchingFields.stream()
                    .filter(e -> ((OpenFieldDelegator) e).getDelegate() instanceof ArrayOpenField)
                    .count();
            if (matchingFields.size() - arraysCount == 1) {
                Optional<IOpenField> f = matchingFields.stream()
                        .filter(e -> !(((OpenFieldDelegator) e).getDelegate() instanceof ArrayOpenField))
                        .findFirst();
                if (f.isPresent()) {
                    bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(ex.getMessage(), node));
                    return f.get();
                }
            }
        }
        throw ex;
    }

    private static boolean isAllowOnlyStrictFieldMatch(IOpenClass type) {
        return type != null && type.getInstanceClass() != null && type.getInstanceClass()
                .isAnnotationPresent(AllowOnlyStrictFieldMatchType.class);
    }

    private boolean isStrictMatch(ISyntaxNode node) {
        return !node.getType().contains(".nostrict");
    }

    private static String withoutSpaces(String name) {
        return WHITESPACE.matcher(name).replaceAll("");
    }
}
