package org.openl.rules.lang.xls.types.meta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.openl.binding.IMemberBoundNode;
import org.openl.rules.lang.xls.syntax.HeaderSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.table.GridTable;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;
import org.openl.rules.table.xls.XlsSheetGridModel;

/**
 * The value of a property in the properties section of a table is read as the type the project gives the property.
 *
 * @author Yury Molchan
 */
class PropertiesMetaInfoTest {

    @Test
    void valueOfAPropertyTheProjectDeclaresHasItsType() throws IOException {
        var definitions = PropertyDefinitions.of(PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
                Map.of("channel.properties", "WEB=Web\nAGENT=Agent\n")));
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Rules");
            sheet.createRow(1).createCell(1).setCellValue("Rules String hello()");
            var properties = sheet.createRow(2);
            properties.createCell(1).setCellValue("properties");
            properties.createCell(2).setCellValue("channel");
            properties.createCell(3).setCellValue("WEB");
            sheet.createRow(3).createCell(1).setCellValue("RET1");
            var grid = XlsSheetGridModel.of(sheet);
            var tsn = new TableSyntaxNode("xls.dt", null, null, new GridTable(1, 1, 3, 3, grid),
                    mock(HeaderSyntaxNode.class));
            var tableProperties = new TableProperties();
            tableProperties.useDefinitions(definitions);
            tableProperties.setPropertiesSection(PropertiesHelper.getPropertiesTableSection(tsn.getTable()));
            tsn.setTableProperties(tableProperties);

            var metaInfo = new BaseMetaInfoReader<>(mock(IMemberBoundNode.class)) {
                @Override
                protected TableSyntaxNode getTableSyntaxNode() {
                    return tsn;
                }

                @Override
                protected CellMetaInfo getBodyMetaInfo(int row, int col) {
                    return null;
                }
            }.getMetaInfo(2, 3);

            assertNotNull(metaInfo);
            assertTrue(metaInfo.isMultiValue());
            var channel = definitions.byName("channel").getType();
            assertEquals(channel.getAggregateInfo().getComponentType(channel), metaInfo.getDataType());
        }
    }
}
