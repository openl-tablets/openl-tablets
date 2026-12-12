package org.openl.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.model.scaffolding.DatatypeModel;
import org.openl.rules.model.scaffolding.FieldModel;
import org.openl.rules.model.scaffolding.InputParameter;
import org.openl.rules.model.scaffolding.SpreadsheetModel;
import org.openl.rules.model.scaffolding.StepModel;
import org.openl.rules.model.scaffolding.TypeInfo;
import org.openl.rules.openapi.OpenAPIModelConverter;
import org.openl.rules.openapi.impl.OpenAPIScaffoldingConverter;

/**
 * Tests which are related to data type models generation.
 */
class DataTypeConverterTest {

    private OpenAPIModelConverter converter;

    @BeforeEach
    void setUp() {
        converter = new OpenAPIScaffoldingConverter();
    }

    @Test
    void testMissedDataTypes() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/datatype/EPBDS-10229_missed_types.json");
        assertEquals(3, projectModel.getDatatypeModels().size());
        Optional<DatatypeModel> driverRisk = projectModel.getDatatypeModels()
                .stream()
                .filter(x -> x.getName().equals("DriverRisk"))
                .findFirst();
        assertTrue(driverRisk.isPresent());

        List<SpreadsheetModel> spreadsheetResultModels = projectModel.getSpreadsheetResultModels();
        Optional<SpreadsheetModel> apiBla = spreadsheetResultModels.stream()
                .filter(x -> x.getName().equals("apiBla"))
                .findFirst();
        assertTrue(apiBla.isPresent());
        var model = apiBla.get();
        List<StepModel> steps = model.getSteps();
        assertEquals(1, steps.size());
        var resultStep = steps.getFirst();
        assertEquals("Result", resultStep.getName());
        assertEquals("= new DriverRisk()", resultStep.getValue());
    }

    @Test
    void testNestingProblem() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/problems/nesting.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertFalse(datatypeModels.isEmpty());
        var datatypeModel = findDataTypeModel(datatypeModels, "AnotherDatatype");
        assertEquals("DriverRisk", datatypeModel.getParent());
        List<FieldModel> fields = datatypeModel.getFields();
        assertFalse(fields.isEmpty());
        var f = fields.stream().findFirst().get();
        assertEquals("category", f.getName());
    }

    @Test
    void testSimpleDatatype() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/datatype/datatype_simple.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(1, datatypeModels.size());
    }

    @Test
    void testDataTypeNesting() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/datatype/datatype_with_parent.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(2, datatypeModels.size());
        var fields = datatypeModels.stream()
                .flatMap(x -> x.getFields().stream())
                .toList();
        assertFalse(fields.isEmpty());
        assertEquals(4, fields.size());
        var datatypeModel = findDataTypeModel(datatypeModels, "Animal");
        assertEquals(2, datatypeModel.getFields().size());
    }

    /** A list of a datatype and its subtypes is read as the datatype. */
    @Test
    void testDatatypeWithSubtypes() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/datatype/datatype_subtypes.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(Set.of("MyDatatype", "MyCustomDatatype"),
                datatypeModels.stream().map(DatatypeModel::getName).collect(Collectors.toSet()));
        assertEquals("MyDatatype", findDataTypeModel(datatypeModels, "MyCustomDatatype").getParent());

        var mySpr = projectModel.getSpreadsheetResultModels()
                .stream()
                .filter(x -> x.getName().equals("mySpr"))
                .findFirst()
                .orElseThrow();
        assertEquals(1, mySpr.getParameters().size());
        assertEquals("MyDatatype", mySpr.getParameters().getFirst().getType().getSimpleName());
        var myField = mySpr.getSteps()
                .stream()
                .filter(step -> step.getName().equals("myField"))
                .findFirst()
                .orElseThrow();
        assertEquals("MyDatatype", myField.getType());
    }

    @Test
    void testMultipleDataTypeNesting() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/datatype/datatypes_multiple_nesting.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(6, datatypeModels.size());
        var fieldModels = datatypeModels.stream()
                .flatMap(x -> x.getFields().stream())
                .toList();
        assertFalse(fieldModels.isEmpty());
        assertEquals(8, fieldModels.size());
        Optional<FieldModel> birthDate = fieldModels.stream().filter(x -> x.getName().equals("birthDate")).findFirst();
        assertTrue(birthDate.isPresent());
        assertEquals("Date", birthDate.get().getType());
        var birthTimeField = findField(fieldModels, "birthTime");
        assertEquals("Date", birthTimeField.getType());
        assertInstanceOf(OffsetDateTime.class, birthTimeField.getDefaultValue());
        Optional<DatatypeModel> crucian = datatypeModels.stream()
                .filter(x -> x.getName().equals("Crucian"))
                .findFirst();
        var crucianModelPresented = crucian.isPresent();
        assertTrue(crucianModelPresented);

        var crucianModel = crucian.get();
        assertNotNull(crucianModel);
        assertEquals("Crucian", crucianModel.getName());
        assertEquals("Fish", crucianModel.getParent());
        assertEquals(1, crucianModel.getFields().size());

        Optional<DatatypeModel> fish = datatypeModels.stream().filter(x -> x.getName().equals("Fish")).findFirst();
        var fishModelPresented = fish.isPresent();
        assertTrue(fishModelPresented);

        var fishModel = fish.get();
        assertNotNull(fishModel);
        assertEquals("Fish", fishModel.getName());
        assertEquals("Animal", fishModel.getParent());
        assertEquals(1, fishModel.getFields().size());

        Optional<DatatypeModel> animal = datatypeModels.stream().filter(x -> x.getName().equals("Animal")).findFirst();
        var animalModelPresented = animal.isPresent();
        assertTrue(animalModelPresented);
        var animalModel = animal.get();
        assertEquals("Animal", animalModel.getName());
        assertNull(animalModel.getParent());
    }

    @Test
    void dataTypeInExpandableRequestBody() throws IOException {
        // project model with expandable request
        var projectModel = converter
                .extractProjectModel("test.converter/datatype/EPBDS-10285_datatype_in_request_body.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        assertEquals(3, datatypeModels.size());
        assertEquals(2, spreadsheetModels.size());
        Optional<SpreadsheetModel> helloKittyOptional = spreadsheetModels.stream()
                .filter(x -> x.getName().equals("HelloKitty"))
                .findFirst();
        assertTrue(helloKittyOptional.isPresent());
        var spreadsheetModel = helloKittyOptional.get();
        List<InputParameter> parameters = spreadsheetModel.getParameters();
        assertEquals(1, parameters.size());
        var ip = parameters.getFirst();
        assertEquals(TypeInfo.Type.DATATYPE, ip.getType().getType());

        // project model with expandable request, but one more datatype has a link to this datatype
        var pm = converter
                .extractProjectModel("test.converter/datatype/EPBDS-10285_datatype_in_request_body_in_field.json");
        assertEquals(4, pm.getDatatypeModels().size());
    }

    @Test
    void dataTypeWithMoreThanLimitFields() throws IOException {
        var projectModel = converter.extractProjectModel(
                "test.converter/datatype/EPBDS-10285_datatype_with_exceeding_limit_fields_number.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        assertEquals(2, datatypeModels.size());
        Optional<SpreadsheetModel> apiTodo = spreadsheetModels.stream()
                .filter(x -> x.getName().equals("apiTodo"))
                .findFirst();
        assertTrue(apiTodo.isPresent());
        assertEquals(12, apiTodo.get().getParameters().size());
    }

    @Test
    void dataTypeNumberValuesTest() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/datatype/EPBDS-10415-types_values.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        var datatypeModel = findDataTypeModel(datatypeModels, "Dynamo");
        assertEquals(List.of(new FieldModel("A", "Double", "0"),
                new FieldModel("B", "Integer", 0),
                new FieldModel("C", "Integer", 0),
                new FieldModel("D", "Double", "2975671681509007947508815"),
                new FieldModel("E", "Integer", 2147483647),
                new FieldModel("F", "Integer", 0)), datatypeModel.getFields());

        List<SpreadsheetModel> spreadsheetResultModels = projectModel.getSpreadsheetResultModels();
        Optional<SpreadsheetModel> apiTodo = spreadsheetResultModels.stream()
                .filter(x -> x.getName().equals("apiTodo"))
                .findFirst();
        assertTrue(apiTodo.isPresent());
        var sm = apiTodo.get();
        Optional<StepModel> cdTcodeValidationResultStep = sm.getSteps()
                .stream()
                .filter(x -> x.getName().equals("CDTcodeValidationResult"))
                .findFirst();
        assertTrue(cdTcodeValidationResultStep.isPresent());
        var stepModel = cdTcodeValidationResultStep.get();
        assertEquals("Integer", stepModel.getType());
        assertEquals("= 0", stepModel.getValue());

        Optional<StepModel> cdTCodeToBeProcessedStep = sm.getSteps()
                .stream()
                .filter(x -> x.getName().equals("CDTCodeToBeProcessed"))
                .findFirst();
        assertTrue(cdTCodeToBeProcessedStep.isPresent());
        var cdTCodeToBeProcessedStepModel = cdTCodeToBeProcessedStep.get();
        assertEquals("Double", cdTCodeToBeProcessedStepModel.getType());
        assertEquals("= 0.0", cdTCodeToBeProcessedStepModel.getValue());
    }

    @Test
    void testLostDatatype() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/datatype/EPBDS-10843_lost_datatype.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(5, datatypeModels.size());
        assertTrue(datatypeModels.stream().anyMatch(model -> model.getName().equals("NewNewDatatype")));
    }

    @Test
    void inheritedTypesKeepTheDeclaredOrderOfTheirFields() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/datatype/datatype_inherited_field_order.json");
        var ownFields = List.of("zeta", "alpha", "vehicleCount", "brand", "mileage");

        var autoPolicy = findDataTypeModel(projectModel.getDatatypeModels(), "AutoPolicy");
        assertEquals("Policy", autoPolicy.getParent());
        assertEquals(ownFields, autoPolicy.getFields().stream().map(FieldModel::getName).toList());

        var policies = projectModel.getDataModels().getFirst();
        assertEquals(Stream.concat(ownFields.stream(), Stream.of("kind", "number")).toList(),
                policies.getDatatypeModel().getFields().stream().map(FieldModel::getName).toList());

        var premium = projectModel.getSpreadsheetResultModels().getFirst();
        assertEquals(ownFields, premium.getParameters().stream().map(InputParameter::getFormattedName).toList());
    }

    @Test
    void anUndeclaredParentIsNoParent() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/datatype/datatype_undeclared_parent.json");
        var datatypeModels = projectModel.getDatatypeModels();

        var orphan = findDataTypeModel(datatypeModels, "Orphan");
        assertNull(orphan.getParent());
        assertEquals(List.of("name"), orphan.getFields().stream().map(FieldModel::getName).toList());

        var child = findDataTypeModel(datatypeModels, "Child");
        assertEquals("Base", child.getParent());
        assertEquals(List.of("age"), child.getFields().stream().map(FieldModel::getName).toList());
    }

    /** A date is read as the midnight of its day in the time zone of the server, which the workbook writer expects. */
    @ParameterizedTest
    @ValueSource(strings = {"America/New_York", "Europe/Berlin"})
    void readsADateAsTheMidnightOfTheServer(String timeZone) throws IOException {
        var defaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone(timeZone));
        try {
            var projectModel = converter
                    .extractProjectModel("test.converter/datatype/datatypes_multiple_nesting.json");
            var fields = projectModel.getDatatypeModels().stream().flatMap(x -> x.getFields().stream()).toList();

            var midnight = LocalDate.of(2017, 7, 21).atStartOfDay(ZoneId.of(timeZone)).toInstant();
            assertEquals(Date.from(midnight), findField(fields, "birthDate").getDefaultValue());
        } finally {
            TimeZone.setDefault(defaultTimeZone);
        }
    }

    private DatatypeModel findDataTypeModel(final Set<DatatypeModel> datatypeModels, final String name) {
        Optional<DatatypeModel> dt = datatypeModels.stream().filter(x -> x.getName().equals(name)).findFirst();
        assertTrue(dt.isPresent());
        return dt.get();
    }

    private FieldModel findField(final List<FieldModel> fields, final String fieldName) {
        Optional<FieldModel> field = fields.stream().filter(x -> x.getName().equals(fieldName)).findFirst();
        assertTrue(field.isPresent());
        return field.get();
    }
}
