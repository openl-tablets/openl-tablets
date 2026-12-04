package org.openl.rules.model.scaffolding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import lombok.Getter;
import lombok.Setter;

public class SpreadsheetModel implements MethodModel {

    @Setter
    private String name;
    private List<InputParameter> parameters;
    @Getter
    @Setter
    private String type;
    @Getter
    @Setter
    private List<StepModel> steps = new ArrayList<>();
    @Setter
    private PathInfo pathInfo;
    private boolean include;

    @Override
    public String getName() {
        return name;
    }

    @Override
    public List<InputParameter> getParameters() {
        return parameters;
    }

    public void setParameters(List<InputParameter> parameters) {
        this.parameters = Optional.ofNullable(parameters).orElseGet(Collections::emptyList);
    }

    @Override
    public PathInfo getPathInfo() {
        return pathInfo;
    }

    @Override
    public boolean isInclude() {
        return include;
    }

    @Override
    public void setInclude(boolean include) {
        this.include = include;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SpreadsheetModel that)) {
            return false;
        }

        if (!Objects.equals(name, that.name)) {
            return false;
        }
        if (!Objects.equals(parameters, that.parameters)) {
            return false;
        }
        if (!Objects.equals(type, that.type)) {
            return false;
        }
        if (!Objects.equals(steps, that.steps)) {
            return false;
        }
        return Objects.equals(pathInfo, that.pathInfo);
    }

    @Override
    public int hashCode() {
        int result = name != null ? name.hashCode() : 0;
        result = 31 * result + (parameters != null ? parameters.hashCode() : 0);
        result = 31 * result + (type != null ? type.hashCode() : 0);
        result = 31 * result + (steps != null ? steps.hashCode() : 0);
        result = 31 * result + (pathInfo != null ? pathInfo.hashCode() : 0);
        return result;
    }
}
