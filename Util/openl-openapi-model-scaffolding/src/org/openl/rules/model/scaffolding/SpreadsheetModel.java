package org.openl.rules.model.scaffolding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@EqualsAndHashCode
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
    @EqualsAndHashCode.Exclude
    private boolean include;

    public void setParameters(List<InputParameter> parameters) {
        this.parameters = Optional.ofNullable(parameters).orElseGet(Collections::emptyList);
    }
}
