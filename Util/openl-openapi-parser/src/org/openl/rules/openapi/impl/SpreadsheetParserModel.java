package org.openl.rules.openapi.impl;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.model.scaffolding.SpreadsheetModel;

@Getter
@Setter
public class SpreadsheetParserModel {
    private SpreadsheetModel model;
    private String returnRef;
    private boolean refIsDataType;
}
