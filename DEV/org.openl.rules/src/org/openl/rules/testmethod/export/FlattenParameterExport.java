package org.openl.rules.testmethod.export;

import java.lang.reflect.Array;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;

import org.openl.rules.testmethod.TestDescription;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.util.ArrayElements;
import org.openl.util.CollectionUtils;

public class FlattenParameterExport extends BaseParameterExport {

    private static final Comparator<FieldDescriptor> FIELD_ORDER = Comparator.comparing(field -> field.getField().getName());

    FlattenParameterExport(Styles styles) {
        super(styles);
    }

    @Override
    int doWrite(SXSSFSheet sheet,
                Cursor start,
                TestUnitsResults test,
                List<List<FieldDescriptor>> nonEmptyFields,
                Boolean skipEmptyParameters) {
        var descriptions = test.getTestSuite().getTests();
        sheet.trackAllColumnsForAutoSizing();
        var rowNum = createAndWriteRowIds(sheet, start, descriptions);
        var params = test.getTestSuite().getTest(0).getExecutionParams();
        for (var pNum = 0; pNum < params.length; pNum++) {
            final var paramN = pNum;
            Function<Object, Optional<Object>> getFieldValueChain = description -> Optional.ofNullable(((TestDescription) description).getExecutionParams())
                    .filter(execParams -> paramN < execParams.length)
                    .map(execParams -> execParams[paramN].getValue());
            var maxArraySize = getMaxArraySize(descriptions, getFieldValueChain);
            var fields = nonEmptyFields.get(pNum);
            if (maxArraySize > 0) {
                // parameter is most likely an array
                for (var i = 0; i < maxArraySize; i++) {
                    final var idx = i;
                    rowNum = createAndWriteRowValues(sheet,
                            new Cursor(rowNum, start.colNum()),
                            params[paramN].getName() + "[" + i + "]",
                            fields,
                            descriptions,
                            getFieldValueChain.andThen(opt -> opt.filter(arr -> idx < Array.getLength(arr))
                                    .map(arr -> ArrayElements.get(arr, idx))),
                            skipEmptyParameters);
                }
            } else {
                rowNum = createAndWriteRowValues(sheet,
                        new Cursor(rowNum, start.colNum()),
                        params[paramN].getName(),
                        fields,
                        descriptions,
                        getFieldValueChain,
                        skipEmptyParameters);
            }
        }
        for (var col = 1; col < descriptions.length + 2; col++) {
            sheet.autoSizeColumn(col);
        }
        return rowNum;
    }

    private int createAndWriteRowIds(Sheet sheet, Cursor start, TestDescription[] descriptions) {
        var colNum = start.colNum();
        var tasks = new TreeSet<>(WriteTask.BY_POSITION);
        tasks.add(new WriteTask(new Cursor(start.rowNum(), colNum++), "ID", styles.header));

        for (var description : descriptions) {
            tasks.add(new WriteTask(new Cursor(start.rowNum(), colNum++), description.getId(), styles.parameterValue));
        }
        performWrite(sheet, start, tasks, colNum - 1);
        return start.rowNum() + 1;
    }

    private int createAndWriteRowValues(Sheet sheet,
                                        Cursor start,
                                        String namePrefix,
                                        List<FieldDescriptor> fields,
                                        TestDescription[] descriptions,
                                        Function<Object, Optional<Object>> getFieldValueChain,
                                        Boolean skipEmptyParameters) {

        var rowNum = start.rowNum();
        if (CollectionUtils.isEmpty(fields)) {
            return writeRowValues(sheet, start, namePrefix, descriptions, getFieldValueChain, skipEmptyParameters);
        }

        fields.sort(FIELD_ORDER);
        for (var field : fields) {
            var fieldChainName = namePrefix + "." + field.getField().getName();
            var nextValueChain = getFieldValueChain.andThen(opt -> opt.map(obj -> ExportUtils.fieldValue(obj, field.getField())));
            var children = field.getChildren();
            if (field.isArray()) {
                var maxSize = getMaxArraySize(descriptions, nextValueChain);
                for (var i = 0; i < maxSize; i++) {
                    final var idx = i;
                    rowNum = createAndWriteRowValues(sheet,
                            new Cursor(rowNum, start.colNum()),
                            fieldChainName + "[" + i + "]",
                            children,
                            descriptions,
                            nextValueChain.andThen(opt -> opt.filter(arr -> idx < Array.getLength(arr))
                                    .map(arr -> ArrayElements.get(arr, idx))),
                            skipEmptyParameters);
                }
            } else {
                rowNum = createAndWriteRowValues(sheet,
                        new Cursor(rowNum, start.colNum()),
                        fieldChainName,
                        children,
                        descriptions,
                        nextValueChain,
                        skipEmptyParameters);
            }
        }
        return rowNum;
    }

    /**
     * Writes a row with the name and the values of a field in all the tests. An empty row is not written when empty
     * parameters are skipped.
     *
     * @return the number of the row to write next
     */
    private int writeRowValues(Sheet sheet,
                               Cursor start,
                               String namePrefix,
                               TestDescription[] descriptions,
                               Function<Object, Optional<Object>> getFieldValueChain,
                               Boolean skipEmptyParameters) {
        var rowNum = start.rowNum();
        var tasks = new TreeSet<>(WriteTask.BY_POSITION);
        var colNum = start.colNum();
        tasks.add(new WriteTask(new Cursor(start.rowNum(), colNum++), namePrefix, styles.header));
        var emptyRow = true;
        for (var description : descriptions) {
            var fieldValue = getFieldValueChain.apply(description).orElse(null);
            if (fieldValue != null && !(fieldValue.getClass().isArray() && Array.getLength(fieldValue) == 0)) {
                emptyRow = false;
            }
            tasks.add(new WriteTask(new Cursor(start.rowNum(), colNum++), fieldValue, styles.parameterValue));
        }
        if (Boolean.TRUE.equals(skipEmptyParameters) && emptyRow) {
            return rowNum;
        }
        performWrite(sheet, start, tasks, colNum - 1);
        return rowNum + 1;
    }

    private static int getMaxArraySize(TestDescription[] descriptions, Function<Object, Optional<Object>> getFieldValueChain) {
        return Stream.of(descriptions)
                .map(desc -> getFieldValueChain.apply(desc).orElse(null))
                .filter(Objects::nonNull)
                .filter(o -> o.getClass().isArray())
                .map(Array::getLength)
                .max(Comparator.naturalOrder())
                .orElse(0);
    }
}
