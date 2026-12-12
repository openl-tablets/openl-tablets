package org.openl.excel.parser;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.poifs.filesystem.FileMagic;
import org.jspecify.annotations.Nullable;

import org.openl.excel.parser.event.EventReader;
import org.openl.excel.parser.markdown.MarkdownReader;
import org.openl.excel.parser.sax.SAXReader;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;

public final class ExcelReaderFactory {

    public static ExcelReaderFactory sequentialFactory() {
        return new ExcelReaderFactory();
    }

    /**
     * Use static create* methods instead
     */
    private ExcelReaderFactory() {
    }

    /**
     * Creates a reader of a file. A Markdown module is told by its extension, an Excel workbook by its content.
     */
    public ExcelReader create(String fileName) {
        if (!FileTypeHelper.isMarkdownFile(fileName)) {
            return create(fileName, null, fileName);
        }
        try {
            return create(Files.newInputStream(Path.of(fileName)), fileName);
        } catch (IOException e) {
            throw new ExcelParseException(e);
        }
    }

    public ExcelReader create(InputStream inputStream) {
        return create(null, inputStream, null);
    }

    /**
     * Creates a reader of a source available only as a stream, such as an entry of an archive.
     *
     * <p>The content tells an Excel workbook, but not a Markdown file: that one is plain text, so its name tells
     * it instead. A Markdown file is read whole at once, and its stream is closed.
     *
     * @param sourceName the file name, path or URI of the source
     */
    public ExcelReader create(InputStream inputStream, String sourceName) {
        if (!FileTypeHelper.isMarkdownFile(sourceName)) {
            return create(null, inputStream, sourceName);
        }
        // A Markdown file is read whole when its reader is created, so the stream is done with, as for a workbook
        try (inputStream) {
            return new MarkdownReader(inputStream, sourceName);
        } catch (IOException e) {
            throw new ExcelParseException(e);
        }
    }

    /**
     * @param fileName   the file to read, or {@code null} to read the stream
     * @param sourceName the file name, path or URI the format error names, if known
     */
    private ExcelReader create(@Nullable String fileName, @Nullable InputStream is, @Nullable String sourceName) {
        var useFile = fileName != null;
        try (var tempStream = FileMagic.prepareToCheckMagic(useFile ? new FileInputStream(fileName) : is)) {
            // Opening the file by name is preferred because using an InputStream has a higher memory footprint than
            // using a File
            if (isXlsx(tempStream, sourceName)) {
                return useFile ? new SAXReader(fileName) : new SAXReader(tempStream);
            }
            return useFile ? new EventReader(fileName) : new EventReader(tempStream);
        } catch (IOException e) {
            throw new ExcelParseException(e);
        }
    }

    /**
     * Checking file extension is not enough: sometimes file has incorrect extension, sometimes we don't have file
     * name at all (only input stream).
     */
    private static boolean isXlsx(InputStream is, @Nullable String sourceName) throws IOException {
        FileMagic fm = FileMagic.valueOf(is);

        return switch (fm) {
            case OLE2 -> false;
            case OOXML -> true;
            default -> throw new ExcelParseException(sourceName == null
                    ? "Unknown file format"
                    : "Unknown file format of '%s'".formatted(FileUtils.getName(sourceName)));
        };
    }
}
