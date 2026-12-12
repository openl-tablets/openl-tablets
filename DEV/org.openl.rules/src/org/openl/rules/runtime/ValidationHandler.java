package org.openl.rules.runtime;

import java.lang.reflect.Array;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.impl.cast.OutsideOfValidDomainException;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.types.DatatypeOpenClass;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ArrayElements;
import org.openl.vm.IRuntimeEnv;

/**
 * Checks that argument values belong to their declared vocabulary domains.
 *
 * <p>Checks vocabulary parameters and fields of OpenL datatypes, including nested objects and array elements.
 * Null values are accepted. Values without a vocabulary domain are left unchanged.
 *
 * <p>A datatype subclass is checked with its own fields when the module knows it, including a subclass declared in
 * a dependent module. A bean of the same datatype from another class loader is checked by its readable properties;
 * a field it does not have is not checked.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ValidationHandler {

    /**
     * Checks the arguments of a rule before it runs.
     *
     * @param module the module that runs the rule, used to find datatype subclasses; {@code null} to use only the
     *               module of each declared datatype
     * @throws OutsideOfValidDomainException when an argument or a datatype field is outside its vocabulary domain
     */
    public static void validateArguments(IMethodSignature methodSignature,
                                         @Nullable IOpenClass module,
                                         IRuntimeEnv env,
                                         @Nullable Object @Nullable [] args) {
        if (args != null) {
            // An argument the signature does not declare has no vocabulary to check.
            var count = Math.min(args.length, methodSignature.getNumberOfParameters());
            for (var i = 0; i < count; i++) {
                doValidate(env, module, args[i], methodSignature.getParameterType(i));
            }
        }
    }

    private static void doValidate(IRuntimeEnv env,
                                   @Nullable IOpenClass module,
                                   @Nullable Object obj,
                                   IOpenClass type) {
        if (obj != null && mayHoldVocabulary(module, type)) {
            if (type.isArray()) {
                doValidateArray(env, module, obj, type);
            } else if (type instanceof DomainOpenClass aliasType) {
                // Remembered for the rule, which checks its alias arguments again
                env.getCheckedAliasValues().check(obj, aliasType);
            } else if (type instanceof DatatypeOpenClass class1) {
                doValidateDatatype(env, module, obj, class1);
            }
        }
    }

    private static void doValidateArray(IRuntimeEnv env,
                                        @Nullable IOpenClass module,
                                        Object objs,
                                        IOpenClass openType) {
        var length = Array.getLength(objs);
        for (var i = 0; i < length; i++) {
            doValidate(env, module, ArrayElements.get(objs, i), openType.getComponentClass());
        }
    }

    private static void doValidateDatatype(IRuntimeEnv env,
                                           @Nullable IOpenClass module,
                                           Object obj,
                                           DatatypeOpenClass datatypeOpenClass) {
        if (!isDatatypeValue(datatypeOpenClass.getInstanceClass(), obj)) {
            return;
        }
        var actualType = actualDatatype(datatypeOpenClass, module, obj);
        // A bean from another class loader is read by its own properties.
        var beanClass = actualType.getInstanceClass().isInstance(obj)
                ? null
                : JavaOpenClass.getOpenClass(obj.getClass());
        for (IOpenField openField : actualType.getFields()) {
            var reader = readerOf(module, beanClass, openField);
            if (reader != null) {
                doValidate(env, module, reader.get(obj, env), openField.getType());
            }
        }
    }

    /**
     * Whether a value of the type may have a vocabulary to check: a value of a vocabulary or of a datatype, or an
     * array of them. A value of any other type, an array of numbers included, is not looked into.
     *
     * <p>A module that runs the rule knows more: a datatype that reaches no vocabulary through its fields and the
     * datatypes that extend it is not looked into either.
     */
    private static boolean mayHoldVocabulary(@Nullable IOpenClass module, IOpenClass type) {
        var known = module instanceof XlsModuleOpenClass rules ? rules.getVocabularyTypes() : null;
        if (known != null) {
            return known.mayHold(type);
        }
        var elementType = VocabularyTypes.elementOf(type);
        return elementType instanceof DomainOpenClass || elementType instanceof DatatypeOpenClass;
    }

    /** A value of the datatype or of its subclass, loaded by this or by another class loader. */
    private static boolean isDatatypeValue(Class<?> expectedClass, Object value) {
        if (expectedClass.isInstance(value)) {
            return true;
        }
        try {
            return Class.forName(expectedClass.getName(), false, value.getClass().getClassLoader()).isInstance(value);
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static DatatypeOpenClass actualDatatype(DatatypeOpenClass declaredType,
                                                    @Nullable IOpenClass module,
                                                    Object value) {
        var className = value.getClass().getName();
        if (declaredType.getInstanceClass().getName().equals(className)) {
            return declaredType;
        }
        for (var scope : new @Nullable IOpenClass[]{module, declaredType.getModule()}) {
            if (scope != null && scope.findType(className) instanceof DatatypeOpenClass type
                    && type.getInstanceClass().getName().equals(className)) {
                return type;
            }
        }
        return declaredType;
    }

    /**
     * The field that reads the value of a datatype field: the field itself, or the property of a bean from another
     * class loader. A field whose value has no vocabulary to check has none.
     */
    private static @Nullable IOpenField readerOf(@Nullable IOpenClass module,
                                                 @Nullable IOpenClass beanClass,
                                                 IOpenField field) {
        if (!mayHoldVocabulary(module, field.getType())) {
            return null;
        }
        return beanClass == null ? field : beanField(beanClass, field.getName());
    }

    /** Finds a bean property by a datatype field name, ignoring the case of the name. */
    private static @Nullable IOpenField beanField(IOpenClass beanClass, String name) {
        try {
            return beanClass.getField(name, false);
        } catch (AmbiguousFieldException e) {
            return null;
        }
    }
}
