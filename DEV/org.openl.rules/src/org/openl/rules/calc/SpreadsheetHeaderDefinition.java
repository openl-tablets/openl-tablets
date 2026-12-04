package org.openl.rules.calc;

import lombok.Getter;
import lombok.Setter;

import org.openl.types.IOpenClass;

@Getter
public class SpreadsheetHeaderDefinition {

    private final int row;
    private final int column;

    @Setter
    private IOpenClass type;
    private final SymbolicTypeDefinition definition;

    public SpreadsheetHeaderDefinition(SymbolicTypeDefinition definition, int row, int column) {
        this.definition = definition;
        this.row = row;
        this.column = column;
    }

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
