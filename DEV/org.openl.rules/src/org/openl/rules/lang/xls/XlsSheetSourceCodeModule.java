package org.openl.rules.lang.xls;

import lombok.Getter;
import org.apache.poi.ss.usermodel.Sheet;

import org.openl.rules.lang.xls.load.SheetLoader;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.util.StringTool;

/**
 * @deprecated It will be removed without replacement.
 */
// The engine still represents every loaded sheet with this module; it has no replacement yet.
@SuppressWarnings("java:S1133")
@Deprecated(since = "5.23.10")
public class XlsSheetSourceCodeModule implements IOpenSourceCodeModule {
    @Getter
    private final XlsWorkbookSourceCodeModule workbookSource;

    @Getter
    private final SheetLoader sheetLoader;

    public XlsSheetSourceCodeModule(int sheetIndex, XlsWorkbookSourceCodeModule workbookSource) {
        this(workbookSource.getWorkbookLoader().getSheetLoader(sheetIndex), workbookSource);
    }

    public XlsSheetSourceCodeModule(SheetLoader sheetLoader, XlsWorkbookSourceCodeModule workbookSource) {
        this.sheetLoader = sheetLoader;
        this.workbookSource = workbookSource;
    }

    public Sheet getSheet() {
        return sheetLoader.getSheet();
    }

    public String getSheetName() {
        return sheetLoader.getSheetName();
    }

    @Override
    public String getFileUri() {
        return workbookSource.getFileUri();
    }

    @Override
    public String getUri() {
        var workbookUri = workbookSource.getUri();
        if (workbookUri == null) {
            // assume that URI is null for virtual grid module, let's try to make it unique
            workbookUri = XlsHelper.VIRTUAL_WORKBOOK_URI_PREFIX + System.identityHashCode(this);
        }
        return workbookUri + "?sheet=" + StringTool.encodeURL(getSheetName());
    }
}
