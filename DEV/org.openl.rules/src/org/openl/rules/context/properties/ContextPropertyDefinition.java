package org.openl.rules.context.properties;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.table.constraints.Constraints;
import org.openl.types.IOpenClass;

@Getter
@Setter
public class ContextPropertyDefinition {

    private String name;

    private IOpenClass type;

    private String description;
    private Constraints constraints;

}
