package org.openl.rules.model.scaffolding.data;

import java.util.List;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import org.openl.rules.model.scaffolding.DatatypeModel;
import org.openl.rules.model.scaffolding.InputParameter;
import org.openl.rules.model.scaffolding.MethodModel;
import org.openl.rules.model.scaffolding.PathInfo;

@EqualsAndHashCode
@Getter
public class DataModel implements MethodModel {

    private final String name;
    private final String type;
    private final PathInfo pathInfo;
    private final DatatypeModel datatypeModel;
    @Setter
    @EqualsAndHashCode.Exclude
    private boolean include;

    public DataModel(String name, String type, PathInfo info, DatatypeModel dataType) {
        this.name = name;
        this.type = type;
        this.pathInfo = info;
        this.datatypeModel = dataType;
    }

    @Override
    public List<InputParameter> getParameters() {
        return List.of();
    }
}
