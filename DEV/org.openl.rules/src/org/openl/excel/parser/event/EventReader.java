package org.openl.excel.parser.event;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;

import lombok.RequiredArgsConstructor;

import org.openl.excel.parser.ExcelParseException;
import org.openl.excel.parser.ExcelReader;
import org.openl.excel.parser.SheetDescriptor;
import org.openl.excel.parser.TableStyles;
import org.openl.rules.table.IGridRegion;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;

@RequiredArgsConstructor
public class EventReader implements ExcelReader {
    private final String fileName;
    private File tempFile;
    private WorkbookListener listener;

    public EventReader(InputStream is) {
        // Save to temp file because using an InputStream has a higher memory footprint than using a File. See POI
        // javadocs.
        tempFile = FileTool.toTempFile(is, "stream.xls");
        if (tempFile == null) {
            throw new ExcelParseException("Cannot copy the workbook into a temporary file.");
        }
        this.fileName = tempFile.getAbsolutePath();
    }

    @Override
    public List<SheetDescriptor> getSheets() {
        if (listener == null) {
            initialize();
        }
        return Collections.unmodifiableList(listener.getSheets());
    }

    @Override
    public Object[][] getCells(SheetDescriptor sheet) {
        if (listener == null) {
            initialize();
        }
        return listener.getCells(sheet);
    }

    @Override
    public boolean isUse1904Windowing() {
        if (listener == null) {
            initialize();
        }
        return listener.isUse1904Windowing();
    }

    @Override
    public TableStyles getTableStyles(SheetDescriptor sheet, IGridRegion tableRegion) {
        try {
            var styleListener = new TableStyleListener((EventSheetDescriptor) sheet, tableRegion);
            styleListener.process(fileName);

            return styleListener.getTableStyles();
        } catch (IOException e) {
            throw new ExcelParseException(e);
        }
    }

    private void initialize() {
        try {
            var workbookListener = new WorkbookListener();
            workbookListener.process(fileName);
            this.listener = workbookListener;
        } catch (IOException e) {
            throw new ExcelParseException(e);
        }
    }

    @Override
    public void close() {
        listener = null;

        FileUtils.deleteQuietly(tempFile);
        tempFile = null;
    }

}
