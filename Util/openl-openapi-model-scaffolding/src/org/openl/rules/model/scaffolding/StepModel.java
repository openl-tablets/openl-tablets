package org.openl.rules.model.scaffolding;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@AllArgsConstructor
@EqualsAndHashCode
@Getter
@Setter
public class StepModel {
    private String name;
    private String type;
    private String value;
}
