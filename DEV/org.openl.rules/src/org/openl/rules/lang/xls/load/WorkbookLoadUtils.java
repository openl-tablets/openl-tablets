package org.openl.rules.lang.xls.load;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.openl.excel.parser.ExcelUtils;
import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.source.IBinarySourceCodeModule;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.util.FileUtils;
import org.openl.util.StringTool;

// Package scope util class
@Slf4j
final class WorkbookLoadUtils {
    private WorkbookLoadUtils() {
    }

    static Workbook loadWorkbook(IOpenSourceCodeModule fileSource) {
        log.debug("Loading workbook '{}'...", fileSource.getUri());
        if (VirtualSourceCodeModule.SOURCE_URI.equals(fileSource.getUri())) {
            var workbook = new XSSFWorkbook();
            // Virtual workbook must have at least one sheet to ensure WorksheetSyntaxNode[] is not empty.
            // This is required by MatchingOpenMethodDispatcher.getDispatcherTable() which adds
            // dynamically generated dispatcher tables to the first worksheet.
            workbook.createSheet("$virtual_sheet$");
            return workbook;
        }

        if (!(fileSource instanceof IBinarySourceCodeModule file)) {
            throw new OpenlNotCheckedException(
                    "Cannot open source '%s': it is not a file.".formatted(nameOf(fileSource)));
        }

        ExcelUtils.configureZipBombDetection();

        try (var is = file.getByteStream()) {
            return WorkbookFactory.create(is);
        } catch (Exception e) {
            log.error("Failed to open the workbook '{}'", fileSource.getUri(), e);

            var message = "Cannot open source file '%s' or file is corrupted: %s".formatted(nameOf(fileSource),
                    ExceptionUtils.getRootCauseMessage(e));
            throw new OpenlNotCheckedException(message, e);
        }
    }

    /**
     * The name of the source for an error message. A URI that cannot be decoded gives its name as it is written.
     */
    private static String nameOf(IOpenSourceCodeModule source) {
        var uri = source.getUri();
        try {
            return FileUtils.getName(StringTool.decodeURL(uri));
        } catch (IllegalArgumentException e) {
            return FileUtils.getName(uri);
        }
    }
}
