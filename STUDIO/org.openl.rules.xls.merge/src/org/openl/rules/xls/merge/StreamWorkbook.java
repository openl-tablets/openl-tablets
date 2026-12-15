package org.openl.rules.xls.merge;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

import lombok.experimental.Delegate;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.jspecify.annotations.Nullable;

import org.openl.util.FileTool;
import org.openl.util.FileUtils;
import org.openl.util.IOUtils;

/**
 * Stream to File workbook delegator
 */
class StreamWorkbook implements Workbook {

    private final File tempFile;
    @Delegate(excludes = NotForwarded.class)
    private final Workbook delegator;

    /**
     * Reads a workbook from a stream through a copy of it in a temporary file.
     *
     * @throws IOException when the stream cannot be copied or read as a workbook; no copy is left behind then
     */
    public StreamWorkbook(InputStream is, boolean readOnly) throws IOException {
        // Save to temp file because using an InputStream has a higher memory footprint than using a File. See POI
        // javadocs.
        var file = FileTool.toTempFile(is, "source.xls");
        if (file == null) {
            throw new IOException("Cannot copy the workbook into a temporary file");
        }
        try {
            this.delegator = open(file, readOnly);
        } catch (IOException | RuntimeException e) {
            FileUtils.deleteQuietly(file);
            throw e;
        }
        this.tempFile = file;
    }

    /**
     * Opens a workbook from a file, telling ZIP bombs apart from workbooks.
     *
     * @throws IOException when the file cannot be read as a workbook
     */
    static Workbook open(File file, boolean readOnly) throws IOException {
        // ZIP bomb detection tuning. Don't disable it by setting it in 0.
        // https://bz.apache.org/bugzilla/show_bug.cgi?id=58499
        // 0.001 is when 1MByte expands to 1 GByte
        ZipSecureFile.setMinInflateRatio(0.001);
        return WorkbookFactory.create(file, null, readOnly);
    }

    @Override
    public void close() throws IOException {
        IOUtils.closeQuietly(delegator);
        FileUtils.deleteQuietly(tempFile);
    }

    /**
     * The sheet of the given name, or {@code null} when the workbook has none.
     */
    @Override
    public @Nullable Sheet getSheet(String name) {
        return delegator.getSheet(name);
    }

    public Workbook unwrap() {
        return delegator;
    }

    /**
     * Opens another copy of the workbook as it was read, for reading only.
     */
    StreamWorkbook reopen() throws IOException {
        try (var input = Files.newInputStream(tempFile.toPath())) {
            return new StreamWorkbook(input, true);
        }
    }

    /** The methods the delegate is not asked for. */
    private interface NotForwarded {
        void forEach(java.util.function.Consumer<? super Sheet> action);
    }
}
