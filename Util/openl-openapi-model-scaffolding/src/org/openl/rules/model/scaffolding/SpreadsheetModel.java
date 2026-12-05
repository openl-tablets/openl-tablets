package org.openl.rules.model.scaffolding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import lombok.Getter;
import lombok.Setter;

@Getter
public class SpreadsheetModel implements MethodModel {

    @Setter
    private String name;
    private List<InputParameter> parameters;
    @Setter
    private String type;
    @Setter
    private List<StepModel> steps = new ArrayList<>();
    @Setter
    private PathInfo pathInfo;
    @Setter
    private boolean include;

    public void setParameters(List<InputParameter> parameters) {
        this.parameters = Optional.ofNullable(parameters).orElseGet(Collections::emptyList);
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof SpreadsheetModel that && Objects.equals(name, that.name)
                && Objects.equals(parameters, that.parameters) && Objects.equals(type, that.type)
                && Objects.equals(steps, that.steps) && Objects.equals(pathInfo, that.pathInfo);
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
