package org.openl.rules.lang.xls;

import lombok.Getter;
import org.apache.poi.ss.SpreadsheetVersion;

@Getter
public class SpreadsheetConstants {

    private final int maxRowIndex;
    private final int maxColumnIndex;

    public SpreadsheetConstants(SpreadsheetVersion spreadsheetVersion) {
        this.maxRowIndex = spreadsheetVersion.getLastRowIndex();
        this.maxColumnIndex = spreadsheetVersion.getLastColumnIndex();
    }
}
