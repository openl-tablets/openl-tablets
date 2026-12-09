package org.openl.rules.table.xls;

import org.apache.poi.ss.util.CellReference;

public final class XlsUtil {

    private XlsUtil() {
    }

    public static String xlsCellPresentation(int x, int y) {
        return CellReference.convertNumToColString(x) + (y + 1);
    }

}
