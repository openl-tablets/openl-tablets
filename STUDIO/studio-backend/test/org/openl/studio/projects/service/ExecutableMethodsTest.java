package org.openl.studio.projects.service;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.openl.CompiledOpenClass;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.data.IDataBase;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.ui.ProjectModel;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;

@ExtendWith(MockitoExtension.class)
class ExecutableMethodsTest {

    private static final String TABLE_URI = "file://test.xlsx#Sheet1!A1";
    private static final String METHOD_NAME = "testMethod";

    @Mock
    private ProjectModel projectModel;

    @Mock
    private IOpenLTable table;

    private void stubTableUri() {
        when(table.getUri()).thenReturn(TABLE_URI);
    }

    // --- resolveMethod ---

    @Test
    void resolveMethod_fromCurrentModule() {
        stubTableUri();
        var method = mock(IOpenMethod.class);
        when(projectModel.getOpenedModuleMethod(TABLE_URI)).thenReturn(method);

        var result = ExecutableMethods.resolveMethod(projectModel, table, true, null);

        assertSame(method, result);
    }

    @Test
    void resolveMethod_fromProject() {
        stubTableUri();
        var method = mock(IOpenMethod.class);
        when(projectModel.getMethod(TABLE_URI)).thenReturn(method);

        var result = ExecutableMethods.resolveMethod(projectModel, table, false, null);

        assertSame(method, result);
    }

    @Test
    void resolveMethod_dispatcher() {
        stubTableUri();
        var dispatcher = mock(OpenMethodDispatcher.class);
        var resolved = mock(IOpenMethod.class);
        when(projectModel.getMethod(TABLE_URI)).thenReturn(dispatcher);
        when(projectModel.getCurrentDispatcherMethod(dispatcher, TABLE_URI)).thenReturn(resolved);

        var result = ExecutableMethods.resolveMethod(projectModel, table, false, null);

        assertSame(resolved, result);
    }

    @Test
    void resolveMethod_dispatcherUnresolved() {
        stubTableUri();
        var dispatcher = mock(OpenMethodDispatcher.class);
        when(projectModel.getMethod(TABLE_URI)).thenReturn(dispatcher);
        when(projectModel.getCurrentDispatcherMethod(dispatcher, TABLE_URI)).thenReturn(null);

        assertThrows(IllegalStateException.class,
                () -> ExecutableMethods.resolveMethod(projectModel, table, false, null));
    }

    @Test
    void resolveMethod_withRuntimeContext_fromProject() {
        stubTableUri();
        var method = mock(IOpenMethod.class);
        var runtimeContext = mock(IRulesRuntimeContext.class);
        var compiledOpenClass = mock(CompiledOpenClass.class);
        var openClass = mock(IOpenClass.class);
        var projectMethod = mock(IOpenMethod.class);
        var signature = mock(IMethodSignature.class);
        var paramTypes = IOpenClass.EMPTY;

        when(projectModel.getMethod(TABLE_URI)).thenReturn(method);
        when(method.getName()).thenReturn(METHOD_NAME);
        when(method.getSignature()).thenReturn(signature);
        when(signature.getParameterTypes()).thenReturn(paramTypes);
        when(projectModel.getCompiledOpenClass()).thenReturn(compiledOpenClass);
        when(compiledOpenClass.getOpenClassWithErrors()).thenReturn(openClass);
        when(openClass.getMethod(METHOD_NAME, paramTypes)).thenReturn(projectMethod);

        var result = ExecutableMethods.resolveMethod(projectModel, table, false, runtimeContext);

        assertSame(projectMethod, result);
    }

    @Test
    void resolveMethod_withRuntimeContext_fromCurrentModule() {
        stubTableUri();
        var method = mock(IOpenMethod.class);
        var runtimeContext = mock(IRulesRuntimeContext.class);
        var compiledOpenClass = mock(CompiledOpenClass.class);
        var openClass = mock(IOpenClass.class);
        var projectMethod = mock(IOpenMethod.class);
        var signature = mock(IMethodSignature.class);
        var paramTypes = IOpenClass.EMPTY;

        when(projectModel.getOpenedModuleMethod(TABLE_URI)).thenReturn(method);
        when(method.getName()).thenReturn(METHOD_NAME);
        when(method.getSignature()).thenReturn(signature);
        when(signature.getParameterTypes()).thenReturn(paramTypes);
        when(projectModel.getOpenedModuleCompiledOpenClass()).thenReturn(compiledOpenClass);
        when(compiledOpenClass.getOpenClassWithErrors()).thenReturn(openClass);
        when(openClass.getMethod(METHOD_NAME, paramTypes)).thenReturn(projectMethod);

        var result = ExecutableMethods.resolveMethod(projectModel, table, true, runtimeContext);

        assertSame(projectMethod, result);
    }

    // --- getDb ---

    @Test
    void getDb_nullProjectModel() {
        assertNull(ExecutableMethods.getDb(null, false));
    }

    @Test
    void getDb_xlsModuleOpenClass() {
        var compiledOpenClass = mock(CompiledOpenClass.class);
        var xlsModule = mock(XlsModuleOpenClass.class);
        var dataBase = mock(IDataBase.class);

        when(projectModel.getCompiledOpenClass()).thenReturn(compiledOpenClass);
        when(compiledOpenClass.getOpenClassWithErrors()).thenReturn(xlsModule);
        when(xlsModule.getDataBase()).thenReturn(dataBase);

        assertSame(dataBase, ExecutableMethods.getDb(projectModel, false));
    }

    @Test
    void getDb_xlsModuleOpenClass_currentModule() {
        var compiledOpenClass = mock(CompiledOpenClass.class);
        var xlsModule = mock(XlsModuleOpenClass.class);
        var dataBase = mock(IDataBase.class);

        when(projectModel.getOpenedModuleCompiledOpenClass()).thenReturn(compiledOpenClass);
        when(compiledOpenClass.getOpenClassWithErrors()).thenReturn(xlsModule);
        when(xlsModule.getDataBase()).thenReturn(dataBase);

        assertSame(dataBase, ExecutableMethods.getDb(projectModel, true));
    }

    @Test
    void getDb_nonXlsModuleOpenClass() {
        var compiledOpenClass = mock(CompiledOpenClass.class);
        var openClass = mock(IOpenClass.class);

        when(projectModel.getCompiledOpenClass()).thenReturn(compiledOpenClass);
        when(compiledOpenClass.getOpenClassWithErrors()).thenReturn(openClass);

        assertNull(ExecutableMethods.getDb(projectModel, false));
    }
}
