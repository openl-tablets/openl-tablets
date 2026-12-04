package org.openl.rules.table.properties.def;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.properties.inherit.InheritanceLevel;

class DefaultPropertyDefinitionsTest {

    @Test
    void dimensionalPropertiesCategoryTest() {
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if (tablePropertyDefinition.isDimensional()) {
                var inheritanceLevels = tablePropertyDefinition.getInheritanceLevel();
                var set = new HashSet<>(Arrays.asList(inheritanceLevels));
                if (!set.contains(InheritanceLevel.CATEGORY)) {
                    fail("All dimensional properties must have CATEGORY inheritance level.");
                }
                if (!set.contains(InheritanceLevel.MODULE)) {
                    fail("All dimensional properties must have MODULE inheritance level.");
                }
                if (!set.contains(InheritanceLevel.TABLE)) {
                    fail("All dimensional properties must have TABLE inheritance level.");
                }
            }
        }
    }

    @Test
    void dimensionalPropertiesNodeTypeTest() {
        var dimensionalPropertiesNodeTypes = EnumSet.of(XlsNodeTypes.XLS_DT,
                XlsNodeTypes.XLS_SPREADSHEET,
                XlsNodeTypes.XLS_TBASIC,
                XlsNodeTypes.XLS_COLUMN_MATCH,
                XlsNodeTypes.XLS_METHOD,
                XlsNodeTypes.XLS_PROPERTIES);
        final var failMessage = "All dimensional properties must have XLS_DT, XLS_SPREADSHEET, XLS_TBASIC, XLS_COLUMN_MATCH, XLS_METHOD, XLS_PROPERTIES only in table types.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if (tablePropertyDefinition.isDimensional()) {
                var set = new HashSet<>(Arrays.asList(tablePropertyDefinition.getTableType()));
                set.retainAll(dimensionalPropertiesNodeTypes);
                assertEquals(dimensionalPropertiesNodeTypes.size(), set.size(), failMessage);
            }
        }
    }

    @Test
    void infoPropertiesInheritanceTypeTest() {
        final var failMessage = "All info properties must have TABLE inheritance level.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if ("Info".equalsIgnoreCase(tablePropertyDefinition.getGroup())) {
                var levels = Arrays.asList(tablePropertyDefinition.getInheritanceLevel());
                assertTrue(levels.contains(InheritanceLevel.TABLE), failMessage);
            }
        }
    }

    @Test
    void versionPropertiesInheritanceTypeTest() {
        final var failMessage = "All version properties must have TABLE inheritance level only.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if ("Version".equalsIgnoreCase(tablePropertyDefinition.getGroup())) {
                assertArrayEquals(new InheritanceLevel[]{InheritanceLevel.TABLE},
                        tablePropertyDefinition.getInheritanceLevel(),
                        failMessage);
            }
        }
    }

    @Test
    void versionPropertiesNodeTypeTest() {
        var dimensionalPropertiesNodeTypes = EnumSet.of(XlsNodeTypes.XLS_DT,
                XlsNodeTypes.XLS_SPREADSHEET,
                XlsNodeTypes.XLS_TBASIC,
                XlsNodeTypes.XLS_COLUMN_MATCH,
                XlsNodeTypes.XLS_METHOD);
        final var failMessage = "All dimensional properties must have XLS_DT, XLS_SPREADSHEET, XLS_TBASIC, XLS_COLUMN_MATCH, XLS_METHOD only in table types.";
        for (TablePropertyDefinition tablePropertyDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if ("Version".equalsIgnoreCase(tablePropertyDefinition.getGroup())) {
                var set = new HashSet<>(Arrays.asList(tablePropertyDefinition.getTableType()));
                set.retainAll(dimensionalPropertiesNodeTypes);
                assertEquals(dimensionalPropertiesNodeTypes.size(), set.size(), failMessage);
            }
        }
    }

    /** The order is a contract: OpenL Studio lists the properties in it. */
    @Test
    void definitionsKeepTheirOrder() {
        var names = Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
            .map(TablePropertyDefinition::getName)
            .toList();

        assertEquals(List.of("name",
            "category",
            "createdBy",
            "createdOn",
            "modifiedBy",
            "modifiedOn",
            "description",
            "tags",
            "effectiveDate",
            "expirationDate",
            "startRequestDate",
            "endRequestDate",
            "caRegions",
            "caProvinces",
            "country",
            "region",
            "currency",
            "lang",
            "lob",
            "origin",
            "usregion",
            "state",
            "version",
            "active",
            "id",
            "buildPhase",
            "validateDT",
            "failOnMiss",
            "scope",
            "priority",
            "datatypePackage",
            "spreadsheetResultPackage",
            "cacheable",
            "recalculate",
            "emptyResultProcessing",
            "precision",
            "tableStructureDetails",
            "autoType",
            "calculateAllCells",
            "parallel",
            "nature"), names);
    }

    @Test
    void businessDefinitionsComeFromTheFiles() {
        var business = Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
            .filter(TablePropertyDefinition::isDimensional)
            .map(DefaultPropertyDefinitionsTest::describe)
            .toList();

        assertEquals(List.of("effectiveDate | Effective Date | java.util.Date | le(currentDate) | < expirationDate | MM/dd/yyyy hh:mm a",
            "expirationDate | Expiration Date | java.util.Date | ge(currentDate) | > effectiveDate | MM/dd/yyyy hh:mm a",
            "startRequestDate | Start Request Date | java.util.Date | le(requestDate) | < endRequestDate | MM/dd/yyyy hh:mm a",
            "endRequestDate | End Request Date | java.util.Date | ge(requestDate) | > startRequestDate | MM/dd/yyyy hh:mm a",
            "caRegions | Canada Region | org.openl.rules.enumeration.CaRegionsEnum[] | contains(caRegion) | - | -",
            "caProvinces | Canada Province | org.openl.rules.enumeration.CaProvincesEnum[] | contains(caProvince) | - | -",
            "country | Countries | org.openl.rules.enumeration.CountriesEnum[] | contains(country) | - | -",
            "region | Region | org.openl.rules.enumeration.RegionsEnum[] | contains(region) | - | -",
            "currency | Currency | org.openl.rules.enumeration.CurrenciesEnum[] | contains(currency) | - | -",
            "lang | Language | org.openl.rules.enumeration.LanguagesEnum[] | contains(lang) | - | -",
            "lob | LOB | java.lang.String[] | contains(lob) | - | -",
            "origin | Origin | org.openl.rules.enumeration.OriginsEnum | - | - | -",
            "usregion | US Region | org.openl.rules.enumeration.UsRegionsEnum[] | contains(usRegion) | - | -",
            "state | US States | org.openl.rules.enumeration.UsStatesEnum[] | contains(usState) | - | -",
            "nature | Nature | java.lang.String | eq(nature) | - | -"), business);
    }

    private static String describe(TablePropertyDefinition definition) {
        var expression = definition.getExpression();
        var constraints = definition.getConstraints();
        return String.join(" | ",
            definition.getName(),
            definition.getDisplayName(),
            definition.getType().getInstanceClass().getCanonicalName(),
            expression == null ? "-" : expression.getMatchExpressionStr(),
            constraints == null ? "-" : constraints.getConstraintsStr(),
            definition.getFormat() == null ? "-" : definition.getFormat());
    }

}
