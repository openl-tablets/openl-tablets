package org.openl.dependency;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.binding.wrapper.WrapperLogic;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.OpenClassDelegator;

public class DependencyOpenClass extends OpenClassDelegator {

    private final Map<IOpenMethod, IOpenMethod> dependencyLogicAppliedToMethodMap = new HashMap<>();

    private final String dependencyName;

    public DependencyOpenClass(String dependencyName, IOpenClass delegate) {
        super(delegate);
        this.dependencyName = Objects.requireNonNull(dependencyName, "dependencyName cannot be null");
    }

    @Override
    public String getName() {
        return dependencyName;
    }

    private IOpenMethod applyDependencyLogicToMethod(IOpenMethod openMethod) {
        if (openMethod != null) {
            return dependencyLogicAppliedToMethodMap.computeIfAbsent(openMethod,
                    method -> WrapperLogic.wrapOpenMethod(method, (XlsModuleOpenClass) getDelegate(), true));
        }
        return openMethod;
    }

    @Override
    public IOpenMethod getMethod(String name, IOpenClass[] classes) {
        var method = super.getMethod(name, classes);
        if (method == null) {
            return null;
        }
        return applyDependencyLogicToMethod(method);
    }

    @Override
    public Collection<IOpenMethod> getMethods() {
        return super.getMethods().stream().map(this::applyDependencyLogicToMethod).toList();
    }
}
