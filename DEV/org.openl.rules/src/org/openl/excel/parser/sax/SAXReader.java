package org.openl.excel.parser.sax;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.poi.ooxml.POIXMLTypeLoader;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.opc.PackageRelationshipTypes;
import org.apache.poi.openxml4j.opc.PackagingURIHelper;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.model.CommentsTable;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.model.ThemesTable;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.xmlbeans.XmlException;
import org.apache.xmlbeans.XmlOptions;
import org.jspecify.annotations.Nullable;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRst;
import org.xml.sax.ContentHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import org.openl.excel.parser.ExcelParseException;
import org.openl.excel.parser.ExcelReader;
import org.openl.excel.parser.ExcelUtils;
import org.openl.excel.parser.ParserDateUtil;
import org.openl.excel.parser.SheetDescriptor;
import org.openl.excel.parser.TableStyles;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.ui.TextRun;
import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.util.FileTool;
import org.openl.util.FileUtils;

public class SAXReader implements ExcelReader {

    private static final ContentHandler NO_HANDLER = new DefaultHandler();
    /** The feature of an XML parser to resolve the namespaces of the names. */
    private static final String NAMESPACES = "http://xml.org/sax/features/namespaces";
    /** The element of the shared strings that holds one string. */
    private static final String SHARED_STRING = "si";

    /** Reads one shared string from where the stream stands: what its element holds, without the element. */
    private static final XmlOptions SHARED_STRING_OPTIONS = new XmlOptions(POIXMLTypeLoader.DEFAULT_XML_OPTIONS)
            .setLoadReplaceDocumentElement(null);

    private final ParserDateUtil parserDateUtil = new ParserDateUtil();

    private final String fileName;
    private File tempFile;

    private boolean use1904Windowing;
    private List<SAXSheetDescriptor> sheets;
    private MinimalStyleTable styleTable;
    /** The shared strings of the workbook, read once for all its sheets. */
    private @Nullable List<@Nullable String> sharedStrings;
    /** The workbook, opened once for all the reads of this reader and closed with it. */
    private @Nullable OPCPackage pkg;

    private @Nullable XMLReader parser;

    public SAXReader(String fileName) {
        this.fileName = fileName;
        ExcelUtils.configureZipBombDetection();
    }

    public SAXReader(InputStream is) {
        // Save to temp file because using an InputStream has a higher memory footprint than using a File. See POI
        // javadocs.
        tempFile = FileTool.toTempFile(is, "stream.xlsx");
        if (tempFile == null) {
            throw new ExcelParseException("Cannot copy the workbook into a temporary file.");
        }
        this.fileName = tempFile.getAbsolutePath();
        ExcelUtils.configureZipBombDetection();
    }

    @Override
    public List<SheetDescriptor> getSheets() {
        if (sheets == null) {
            try {
                var handler = new WorkbookHandler();

                // process the first sheet
                var r = new XSSFReader(pkg());
                try (var workbookData = r.getWorkbookData()) {
                    parse(workbookData, handler);
                }

                use1904Windowing = handler.isUse1904Windowing();

                sheets = handler.getSheetDescriptors();
            } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException e) {
                throw new ExcelParseException(e);
            }
        }

        return Collections.unmodifiableList(sheets);
    }

    @Override
    public Object[][] getCells(SheetDescriptor sheet) {
        var saxSheet = (SAXSheetDescriptor) sheet;
        try {
            var r = new XSSFReader(pkg());

            initializeNeededData(r);

            if (sharedStrings == null) {
                sharedStrings = readSharedStrings(pkg());
            }
            var handler = new SheetHandler(sharedStrings,
                    use1904Windowing,
                    styleTable,
                    parserDateUtil);

            try (var sheetData = r.getSheet(saxSheet.getRelationId())) {
                parse(sheetData, handler, false);
            }

            var start = handler.getStart();
            saxSheet.setFirstRowNum(start.getRow());
            saxSheet.setFirstColNum(start.getColumn());

            return handler.getCells();
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException e) {
            throw new ExcelParseException(e);
        }
    }

    @Override
    public boolean isUse1904Windowing() {
        // Initialize use1904Windowing property if it's not initialized yet
        if (sheets == null) {
            getSheets();
        }

        return use1904Windowing;
    }

    @Override
    public TableStyles getTableStyles(SheetDescriptor sheet, IGridRegion tableRegion) {
        var saxSheet = (SAXSheetDescriptor) sheet;
        try {

            var r = new XSSFReader(pkg());

            initializeNeededData(r);

            var styleIndexHandler = new StyleIndexHandler(tableRegion, saxSheet.getIndex());

            try (var sheetData = r.getSheet(saxSheet.getRelationId())) {
                parse(sheetData, styleIndexHandler);
            }

            var stylesTable = r.getStylesTable();
            return new SAXTableStyles(tableRegion,
                    styleIndexHandler.getCellIndexes(),
                    stylesTable,
                    getSheetComments(pkg(), saxSheet),
                    styleIndexHandler.getFormulas(),
                    readTextRuns(r, stylesTable, styleIndexHandler.getSharedStrings()));
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException e) {
            throw new ExcelParseException(e);
        }
    }

    /**
     * Reads the runs of the shared strings the cells of a table hold. A cell whose text takes the font of its cell
     * is left out.
     *
     * <p>The shared strings of the whole workbook are streamed, and only the strings the table holds are read with
     * their runs: the strings of a large workbook are never held at once.
     */
    private static Map<CellAddress, List<TextRun>> readTextRuns(XSSFReader r,
                                                               StylesTable stylesTable,
                                                               Map<CellAddress, Integer> sharedStrings)
            throws IOException, InvalidFormatException {
        if (sharedStrings.isEmpty()) {
            return Map.of();
        }
        var items = readItemRuns(r, stylesTable, new HashSet<>(sharedStrings.values()));
        var runs = new HashMap<CellAddress, List<TextRun>>();
        sharedStrings.forEach((cell, index) -> Optional.ofNullable(items.get(index))
                .ifPresent(textRuns -> runs.put(cell, textRuns)));
        return runs;
    }

    /**
     * The runs of the shared strings asked for, by their index; a string with no font of its own is left out.
     *
     * @param wanted the indexes of the strings to read; each is taken out once its string is read
     */
    private static Map<Integer, List<TextRun>> readItemRuns(XSSFReader r,
                                                           StylesTable stylesTable,
                                                           Set<Integer> wanted) throws IOException,
            InvalidFormatException {
        var themes = stylesTable.getTheme();
        var items = new HashMap<Integer, List<TextRun>>();
        try (var data = r.getSharedStringsData()) {
            var reader = XMLHelper.newXMLInputFactory().createXMLStreamReader(data);
            try {
                var index = 0;
                // The reading stops once the last string asked for is read.
                while (!wanted.isEmpty() && reader.hasNext()) {
                    if (reader.next() == XMLStreamConstants.START_ELEMENT
                            && SHARED_STRING.equals(reader.getLocalName())) {
                        if (wanted.remove(index)) {
                            readItemRuns(reader, index, themes, items);
                        }
                        index++;
                    }
                }
            } finally {
                reader.close();
            }
        } catch (XMLStreamException | XmlException e) {
            throw new ExcelParseException(e);
        }
        return items;
    }

    /** Reads the runs of the shared string the reader stands at; a string with no font of its own is left out. */
    private static void readItemRuns(XMLStreamReader reader,
                                     int index,
                                     @Nullable ThemesTable themes,
                                     Map<Integer, List<TextRun>> items) throws XmlException {
        var item = CTRst.Factory.parse(reader, SHARED_STRING_OPTIONS);
        var runs = PoiExcelHelper.getTextRuns(new XSSFRichTextString(item), null, themes);
        if (!runs.isEmpty()) {
            items.put(index, runs);
        }
    }

    @Override
    public void close() {
        if (pkg != null) {
            // Closing a package saves it, which a package open to read refuses: it is reverted instead
            pkg.revert();
            pkg = null;
        }
        styleTable = null;
        sharedStrings = null;
        sheets = null;
        parser = null;
        use1904Windowing = false;

        FileUtils.deleteQuietly(tempFile);
        tempFile = null;
        parserDateUtil.reset();
    }

    private void initializeNeededData(XSSFReader r) throws InvalidFormatException {
        // Ensure that needed settings were read from workbook and styles files
        if (sheets == null) {
            getSheets();
        }

        if (styleTable == null) {
            parseStyles(r, pkg());
        }
    }

    /** The texts of the shared strings; no text when the workbook has no part with them. */
    private List<@Nullable String> readSharedStrings(OPCPackage opc)
            throws IOException, SAXException, ParserConfigurationException {
        var handler = new SharedStringsHandler();
        var parts = opc.getPartsByContentType(XSSFRelation.SHARED_STRINGS.getContentType());
        if (!parts.isEmpty()) {
            try (var data = parts.getFirst().getInputStream()) {
                parse(data, handler, false);
            }
        }
        return handler.getStrings();
    }

    private void parseStyles(XSSFReader r, OPCPackage opc) {
        var parts = opc.getPartsByContentType(XSSFRelation.STYLES.getContentType());
        if (parts.isEmpty()) {
            return;
        }

        try (var stylesData = r.getStylesData()) {
            var styleHandler = new StyleHandler();
            parse(stylesData, styleHandler);
            styleTable = styleHandler.getStyleTable();
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException e) {
            throw new ExcelParseException(e);
        }
    }

    private CommentsTable getSheetComments(OPCPackage opc, SAXSheetDescriptor sheet) {
        try {
            // Get workbook part
            var workbookRel = opc.getRelationshipsByType(PackageRelationshipTypes.CORE_DOCUMENT)
                    .getRelationship(0);
            var workbookPart = opc.getPart(workbookRel);

            // Find sheet part by relation id
            var sheetRel = workbookPart.getRelationship(sheet.getRelationId());
            var sheetPart = opc.getPart(PackagingURIHelper.createPartName(sheetRel.getTargetURI()));

            var commentRelList = sheetPart
                    .getRelationshipsByType(XSSFRelation.SHEET_COMMENTS.getRelation());
            if (!commentRelList.isEmpty()) {
                // Comments have only one relationship
                var commentRel = commentRelList.getRelationship(0);
                var commentPart = opc.getPart(PackagingURIHelper.createPartName(commentRel.getTargetURI()));

                return new CommentsTable(commentPart);
            }

            return null;
        } catch (InvalidFormatException | IOException e) {
            return null;
        }
    }

    /**
     * Reads a part of the workbook with the one XML parser of this reader. The workbook, its styles and each of its
     * sheets are parts, and making a parser costs more than reading a small sheet.
     */
    private void parse(InputStream part,
                       ContentHandler handler) throws IOException, SAXException, ParserConfigurationException {
        parse(part, handler, true);
    }

    /**
     * @param namespaces whether the parser resolves the namespaces; a handler that does it itself is given the names
     *                   as they are written
     */
    private void parse(InputStream part,
                       ContentHandler handler,
                       boolean namespaces) throws IOException, SAXException, ParserConfigurationException {
        if (parser == null) {
            parser = XMLHelper.newXMLReader();
        }
        parser.setFeature(NAMESPACES, namespaces);
        parser.setContentHandler(handler);
        try {
            parser.parse(new InputSource(part));
        } finally {
            // The parser outlives the part: it must not keep the cells the handler has read
            parser.setContentHandler(NO_HANDLER);
        }
    }

    private OPCPackage pkg() throws InvalidFormatException {
        if (pkg == null) {
            pkg = OPCPackage.open(fileName, PackageAccess.READ);
        }
        return pkg;
    }
}
