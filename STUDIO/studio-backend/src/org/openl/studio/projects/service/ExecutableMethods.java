package org.openl.studio.projects.service;

import org.openl.CompiledOpenClass;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.data.IDataBase;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.ui.ProjectModel;
import org.openl.types.IOpenMethod;

/**
 * Finds what the executions of a table (run, trace, benchmark, test input) work on: the method to execute and the
 * data of the module.
 */
public final class ExecutableMethods {

    private ExecutableMethods() {
    }

    /**
     * Resolves the executable method from a table. Without runtime context, a dispatcher uses the requested table
     * URI. With runtime context, execution uses the project's dispatcher so context can select the version.
     *
     * @param table               the table to resolve
     * @param currentOpenedModule if true, resolve from the currently opened module
     * @param runtimeContext      if non-null, re-resolve the method at the project level
     * @return the resolved method
     * @throws IllegalStateException if a dispatcher method cannot be resolved
     */
    public static IOpenMethod resolveMethod(ProjectModel projectModel,
                                               IOpenLTable table,
                                               boolean currentOpenedModule,
                                               IRulesRuntimeContext runtimeContext) {
        var uri = table.getUri();
        IOpenMethod method = currentOpenedModule
                ? projectModel.getOpenedModuleMethod(uri)
                : projectModel.getMethod(uri);

        if (method instanceof OpenMethodDispatcher && runtimeContext == null) {
            method = projectModel.getCurrentDispatcherMethod(method, uri);
            if (method == null) {
                throw new IllegalStateException("Failed to resolve dispatcher method for table: " + uri);
            }
        }

        return resolveMethod(projectModel, method, currentOpenedModule, runtimeContext);
    }

    /** Resolves a selected table version against the project when runtime context is supplied. */
    public static IOpenMethod resolveMethod(ProjectModel projectModel,
                                               IOpenMethod method,
                                               boolean currentOpenedModule,
                                               IRulesRuntimeContext runtimeContext) {
        if (runtimeContext != null) {
            method = compiledOpenClass(projectModel, currentOpenedModule).getOpenClassWithErrors()
                    .getMethod(method.getName(), method.getSignature().getParameterTypes());
        }

        return method;
    }

    /**
     * The compiled state an execution runs against: the whole project, or only the module that is open.
     *
     * @param currentOpenedModule if true, use the currently opened module
     * @return the compiled state to execute against
     */
    public static CompiledOpenClass compiledOpenClass(ProjectModel projectModel, boolean currentOpenedModule) {
        return currentOpenedModule
                ? projectModel.getOpenedModuleCompiledOpenClass()
                : projectModel.getCompiledOpenClass();
    }

    /**
     * Retrieves the {@link IDataBase} from the project model's compiled class.
     *
     * @param currentOpenedModule if true, use the currently opened module
     * @return the database, or {@code null} if unavailable
     */
    public static IDataBase getDb(ProjectModel projectModel, boolean currentOpenedModule) {
        if (projectModel == null) {
            return null;
        }
        var moduleClass = compiledOpenClass(projectModel, currentOpenedModule).getOpenClassWithErrors();
        if (moduleClass instanceof XlsModuleOpenClass xlsModuleOpenClass) {
            return xlsModuleOpenClass.getDataBase();
        }
        return null;
    }

}
