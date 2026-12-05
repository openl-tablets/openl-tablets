package org.openl.rules.calc;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.types.IOpenClass;

@Getter
@RequiredArgsConstructor
public class SpreadsheetHeaderDefinition {

    private final SymbolicTypeDefinition definition;
    private final int row;
    private final int column;

    @Setter
    private IOpenClass type;

    public String getDefinitionName() {
        if (definition != null && definition.getName() != null) {
            return definition.getName().getIdentifier();
        }
        return null;
    }

    public boolean isRow() {
        return row >= 0;
    }
}
