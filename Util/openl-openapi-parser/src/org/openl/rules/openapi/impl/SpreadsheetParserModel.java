package org.openl.rules.openapi.impl;

import java.util.Objects;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.model.scaffolding.SpreadsheetModel;

@Getter
public class SpreadsheetParserModel {
    @Setter
    private SpreadsheetModel model;
    @Setter
    private String returnRef;
    private boolean refIsDataType;

    public void setStoreInModels(boolean hasSelfLink) {
        this.refIsDataType = hasSelfLink;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof SpreadsheetParserModel that && refIsDataType == that.refIsDataType
                && Objects.equals(model, that.model) && Objects.equals(returnRef, that.returnRef);
    }

    @Override
    public int hashCode() {
        int result = model != null ? model.hashCode() : 0;
        result = 31 * result + (returnRef != null ? returnRef.hashCode() : 0);
        result = 31 * result + (refIsDataType ? 1 : 0);
        return result;
    }
}
