package org.openl.rules.model.scaffolding;

import java.util.List;

public interface MethodModel extends Model {

    PathInfo getPathInfo();

    List<InputParameter> getParameters();

    boolean isInclude();

    void setInclude(boolean include);
}
