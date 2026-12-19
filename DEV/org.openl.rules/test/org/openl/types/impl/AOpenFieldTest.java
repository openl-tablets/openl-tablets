package org.openl.types.impl;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.IRuntimeEnv;

/**
 * A field tells the type that declares it; a field made without such a type tells none.
 *
 * @author Yury Molchan
 */
class AOpenFieldTest {

    @Test
    void tellsTheTypeThatDeclaresIt() {
        var field = new Field("amount", JavaOpenClass.DOUBLE, JavaOpenClass.OBJECT);

        assertSame(JavaOpenClass.OBJECT, field.getDeclaringClass());
        assertSame(JavaOpenClass.DOUBLE, field.getType());
    }

    @Test
    void tellsNoTypeWhenItIsMadeWithoutOne() {
        assertNull(new Field("amount", JavaOpenClass.DOUBLE).getDeclaringClass());
        assertNull(new ConstantOpenField().getDeclaringClass());
    }

    @Test
    void keepsTheModuleThatDeclaresAConstant() {
        var module = mock(XlsModuleOpenClass.class);

        var constant = new ConstantOpenField("Rate", 0.5, "0.5", JavaOpenClass.DOUBLE, module, null);

        assertSame(module, constant.getDeclaringClass());
    }

    private static final class Field extends AOpenField {

        private Field(String name, IOpenClass type) {
            super(name, type);
        }

        private Field(String name, IOpenClass type, IOpenClass declaringClass) {
            super(name, type, declaringClass);
        }

        @Override
        public Object get(Object target, IRuntimeEnv env) {
            return null;
        }
    }
}
