package org.openl.rules.model.scaffolding;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

@EqualsAndHashCode
@RequiredArgsConstructor
@Getter
public class ParameterModel implements InputParameter {

    private final TypeInfo type;
    private final String formattedName;
    private final String originalName;
    @Setter
    private In in;

    public ParameterModel(TypeInfo type, String formattedName) {
        this.type = type;
        this.formattedName = formattedName;
        this.originalName = formattedName;
    }
}
