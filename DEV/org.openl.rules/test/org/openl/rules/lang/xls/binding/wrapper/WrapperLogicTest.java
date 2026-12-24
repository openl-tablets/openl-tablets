package org.openl.rules.lang.xls.binding.wrapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import org.openl.binding.impl.cast.IOpenCast;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.method.table.TableMethod;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.types.impl.MethodSignature;
import org.openl.types.impl.ParameterDeclaration;
import org.openl.types.java.JavaOpenClass;
import org.openl.vm.SimpleRuntimeEnv;

/**
 * A rule is wrapped anew in every module that takes it from another one.
 *
 * @author Yury Molchan
 */
class WrapperLogicTest {

    private final TableMethod rule = rule("lob");

    @Test
    void aRuleWithoutContextValuesHasOneInjectorInAllModules() {
        var plain = rule(null);
        var own = wrap(plain, module(PropertyModel.builtIn(), "Own"));
        var taken = wrap(own, module(PropertyModel.builtIn(), "Taken"));

        assertNotSame(own, taken);
        assertSame(plain, taken.getDelegate());
        assertSame(own.getContextPropertiesInjector(), taken.getContextPropertiesInjector());
    }

    /** A library imported by one of the modules may convert the value of an argument in its own way. */
    @Test
    void eachModuleConvertsAContextValueItself() {
        var own = wrap(rule, module(PropertyModel.builtIn(), "Own"));
        var taken = wrap(own, module(PropertyModel.builtIn(), "Taken"));

        assertEquals("Own Auto", injectedLob(own));
        assertEquals("Taken Auto", injectedLob(taken));
    }

    /** The context of another model takes the value by the type its own list of the property gives. */
    @Test
    void aModuleOfAnotherModelTakesTheTypesOfItsContext() {
        var model = mock(PropertyModel.class);
        when(model.derived(any(), any())).thenReturn(Map.of("lob", JavaOpenClass.OBJECT));
        var module = module(model, "Taken");
        var taken = wrap(wrap(rule, module(PropertyModel.builtIn(), "Own")), module);

        assertEquals("Taken Auto", injectedLob(taken));
        verify(module.getRulesModuleBindingContext()).getCast(JavaOpenClass.STRING, JavaOpenClass.OBJECT);
    }

    private static IRulesMethodWrapper wrap(Object method, XlsModuleOpenClass module) {
        return assertInstanceOf(IRulesMethodWrapper.class,
                WrapperLogic.wrapOpenMethod((TableMethod) method, module, false));
    }

    private static String injectedLob(IRulesMethodWrapper wrapper) {
        var env = new SimpleRuntimeEnv();
        wrapper.getContextPropertiesInjector().push(new Object[]{"Auto"}, env, env);
        return ((IRulesRuntimeContext) env.getContext()).getLob();
    }

    private static TableMethod rule(@Nullable String contextProperty) {
        var rule = mock(TableMethod.class, RETURNS_DEEP_STUBS);
        when(rule.getType()).thenReturn(JavaOpenClass.STRING);
        var line = new ParameterDeclaration(JavaOpenClass.STRING, "line", contextProperty);
        when(rule.getSignature()).thenReturn(new MethodSignature(line));
        return rule;
    }

    private static XlsModuleOpenClass module(PropertyModel model, String name) {
        var cast = mock(IOpenCast.class);
        when(cast.isImplicit()).thenReturn(true);
        when(cast.convert(any())).thenAnswer(call -> name + " " + call.getArgument(0));
        var context = mock(RulesModuleBindingContext.class);
        when(context.getCast(any(), any())).thenReturn(cast);
        var module = mock(XlsModuleOpenClass.class);
        when(module.getPropertyModel()).thenReturn(model);
        when(module.getRulesModuleBindingContext()).thenReturn(context);
        return module;
    }
}
