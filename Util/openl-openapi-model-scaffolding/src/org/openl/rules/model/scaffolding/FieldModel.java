package org.openl.rules.model.scaffolding;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@AllArgsConstructor
@EqualsAndHashCode
@RequiredArgsConstructor
@Getter
public class FieldModel {

    private final String name;
    private final String type;
    private Object defaultValue;
}
