package org.openl.rules.calc;

import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.openl.rules.calc.SpreadsheetResultBeanByteCodeGenerator.FieldDescription;

/**
 * Generates the bean of a spreadsheet result for the tests of its OpenAPI schema.
 *
 * <p>It lives in the package of the generator to make a bean of a few properties that is shared out among
 * interfaces as a bean with more properties than one Java class has room for is.
 *
 * @author Yury Molchan
 */
public final class SpreadsheetResultBeans {

    private SpreadsheetResultBeans() {
    }

    /**
     * Generates and loads the bean {@code Policy} of five cells.
     *
     * @param partSize  the largest number of the properties a class declares
     * @param anyResult whether the bean is generated as the bean of any spreadsheet result, which hides its
     *                  properties from the schema
     */
    public static Class<?> policy(int partSize, boolean anyResult) {
        var fields = List.of(new FieldDescription(Double.class.getCanonicalName(), "Premium", null, null, null),
                new FieldDescription(String.class.getCanonicalName(),
                        "Kind",
                        null,
                        "The kind of the policy",
                        new String[]{"Auto", "Home"}),
                new FieldDescription(Integer.class.getCanonicalName(), "Count", null, null, null),
                new FieldDescription(String[].class.getCanonicalName(), "Absent", null, null, null),
                new FieldDescription(Integer.class.getCanonicalName(), "Total", null, null, null));
        UnaryOperator<byte[]> decorator = anyResult
                ? new SwaggerSchemaSprBeanByteCodeDecorator(false, Set.of())::decorate
                : UnaryOperator.identity();
        var classes = SpreadsheetResultBeanByteCodeGenerator
                .byteCode("org.openl.generated.spreadsheetresults.Policy", fields, decorator, partSize);
        var loader = new ClassLoader(SpreadsheetResultBeans.class.getClassLoader()) {
            private Class<?> define(byte[] byteCode) {
                return defineClass(null, byteCode, 0, byteCode.length);
            }
        };
        Class<?> beanClass = null;
        for (var byteCode : classes.values()) {
            beanClass = loader.define(byteCode);
        }
        return beanClass;
    }
}
