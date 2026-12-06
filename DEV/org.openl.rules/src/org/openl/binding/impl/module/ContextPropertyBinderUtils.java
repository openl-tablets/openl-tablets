package org.openl.binding.impl.module;

import org.openl.binding.IBindingContext;
import org.openl.binding.impl.cast.EnumToStringCast;
import org.openl.binding.impl.cast.INestedCastOpenCast;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.cast.StringToEnumCast;
import org.openl.rules.context.ContextAttributes;
import org.openl.types.IOpenClass;

public final class ContextPropertyBinderUtils {

    private ContextPropertyBinderUtils() {
    }

    public static String validateContextProperty(String contextProperty,
                                                 IOpenClass expectedType,
                                                 IBindingContext bindingContext) {
        String errorMessage = null;
        var attributes = ContextAttributes.types(bindingContext.getExternalParams());
        IOpenClass contextPropertyType = attributes.get(contextProperty);
        if (contextPropertyType == null) {
            errorMessage = "Property '%s' is not found in the context. Available properties: [%s].".formatted(
                    contextProperty,
                    String.join(", ", attributes.keySet()));
        } else {
            IOpenCast openCast = null;
            try {
                openCast = bindingContext.getCast(expectedType, contextPropertyType);
            } catch (NullPointerException ignored) {
                // the cast lookup fails on a datatype whose Java class is not generated yet, which counts as no cast
            }
            if (isNonValidCastForContextProperty(openCast)) {
                errorMessage = "Type mismatch for context property '%s'. Cannot convert from '%s' to '%s'.".formatted(
                        contextProperty,
                        expectedType.getName(),
                        contextPropertyType.getName());
            }
        }
        return errorMessage;
    }

    public static boolean isNonValidCastForContextProperty(IOpenCast openCast) {
        return openCast == null || !openCast.isImplicit() && !(extractIfNestedOpenCast(
                openCast) instanceof EnumToStringCast) && !(extractIfNestedOpenCast(openCast) instanceof StringToEnumCast);
    }

    private static IOpenCast extractIfNestedOpenCast(IOpenCast openCast) {
        if (openCast instanceof INestedCastOpenCast nestedCastOpenCast && nestedCastOpenCast.hasNestedOpenCast()) {
            return nestedCastOpenCast.getNestedOpenCast();
        }
        return openCast;
    }

}
