package org.openl.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import org.openl.rules.model.scaffolding.DatatypeModel;
import org.openl.rules.model.scaffolding.InputParameter;
import org.openl.rules.model.scaffolding.SpreadsheetModel;
import org.openl.rules.model.scaffolding.StepModel;
import org.openl.rules.model.scaffolding.TypeInfo;
import org.openl.rules.model.scaffolding.data.DataModel;
import org.openl.rules.openapi.OpenAPIModelConverter;
import org.openl.rules.openapi.RefusedReferenceException;
import org.openl.rules.openapi.impl.OpenAPIScaffoldingConverter;

class OpenAPIConverterTest {

    private static final String SPREADSHEET_RESULT = "SpreadsheetResult";
    private static final String GENERATED_INPUT_TYPES = "test.converter/spreadsheets/EPBDS-10939-parameters.json";

    private OpenAPIModelConverter converter;

    @BeforeEach
    void setUp() {
        converter = new OpenAPIScaffoldingConverter();
    }

    @Test
    void testAutoPolicyJson() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/Example3-AutoPolicyCalculationOpenAPI.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<DataModel> dataModels = projectModel.getDataModels();
        assertEquals(4, datatypeModels.size());
        assertEquals(14, dataModels.size());
        assertEquals(25, spreadsheetModels.size());
    }

    @Test
    void testBankRating() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/BankRating.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<DataModel> dataModels = projectModel.getDataModels();
        assertEquals(5, datatypeModels.size());
        assertEquals(4, dataModels.size());
        assertEquals(33, spreadsheetModels.size());
        assertTrue(projectModel.isRuntimeContextProvided());
    }

    @Test
    void testFolderWithJsonFiles() throws IOException {
        var folder = Path.of("test-resources/test.converter/external_links");
        var projectModel = converter.extractProjectModel(folder.resolve("Driver.json").toString(), folder);
        assertNotNull(projectModel.getName());
        assertEquals("Example, Multiple Files", projectModel.getName());

        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(7, datatypeModels.size());

        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        assertEquals(2, spreadsheetModels.size());

        var dsModel = findSpreadsheetByName(spreadsheetModels, "drivers");
        List<InputParameter> dsParameters = dsModel.getParameters();
        assertEquals(1, dsParameters.size());
        var dsParam = dsParameters.getFirst();
        assertEquals("someValue", dsParam.getFormattedName());
        var dsType = dsParam.getType();
        validateTypeInfo("SomeValue", dsType.getSimpleName(), "SomeValue", dsType.getJavaName());
        assertEquals(TypeInfo.Type.DATATYPE, dsType.getType());
    }

    @Test
    void fileThatStandsAloneRefersToNoOtherFile() {
        var file = Path.of("test-resources/test.converter/external_links/Driver.json").toString();

        var refused = assertThrows(RefusedReferenceException.class, () -> converter.extractProjectModel(file));

        assertEquals("The reference 'Address.json' in 'Driver.json' is refused: it leads outside the project.",
                refused.getMessage());
    }

    @Test
    void testReusableBodyJsonWhichWillBeExpanded() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/reusable/request/reusable_request_body_once.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        assertEquals(2, datatypeModels.size());
        assertEquals(1, spreadsheetModels.size());
        var sprResult = spreadsheetModels.getFirst();
        List<InputParameter> parameters = sprResult.getParameters();
        assertEquals(1, parameters.size());
        var param = parameters.getFirst();
        var type = param.getType();
        validateTypeInfo("RequestModel", type.getSimpleName(), "RequestModel", type.getJavaName());
        assertEquals(TypeInfo.Type.DATATYPE, type.getType());
        assertNull(param.getIn());
    }

    @Test
    void testReusableBodyWhichWillBeDataType() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/reusable/request/reusable_request_body_twice.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        assertEquals(2, datatypeModels.size());
        assertEquals(2, spreadsheetModels.size());
        var oneMoreTestSpreadsheet = spreadsheetModels.getFirst();
        List<InputParameter> parameters = oneMoreTestSpreadsheet.getParameters();
        assertEquals(1, parameters.size());
        var param = parameters.getFirst();
        assertEquals("requestModel", param.getFormattedName());
        var type = param.getType();
        assertEquals("RequestModel", type.getSimpleName());
        assertNull(param.getIn());
        assertEquals(TypeInfo.Type.DATATYPE, type.getType());
    }

    @Test
    void testReusableResponse() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/reusable/response/reusable_response.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(2, datatypeModels.size());
        Optional<DatatypeModel> optionalDatatypeModel = datatypeModels.stream()
                .filter(x -> x.getName().equals("MyModel"))
                .findAny();
        assertTrue(optionalDatatypeModel.isPresent());
        var datatypeModel = optionalDatatypeModel.get();
        assertEquals("MyModel", datatypeModel.getName());
        assertEquals(3, datatypeModel.getFields().size());

        Optional<DatatypeModel> optionalRequestModel = datatypeModels.stream()
                .filter(x -> x.getName().equals("RequestModel"))
                .findAny();
        assertTrue(optionalRequestModel.isPresent());
        var requestModel = optionalRequestModel.get();
        assertEquals(1, requestModel.getFields().size());

        // The media types come from the referenced request body and response
        var pathInfo = projectModel.getSpreadsheetResultModels().getFirst().getPathInfo();
        assertEquals("application/json", pathInfo.getConsumes());
        assertEquals("application/json", pathInfo.getProduces());
    }

    @Test
    void testUnresolvedResponseHeaderIsSkipped() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/reusable/header/missing_header.yaml");
        assertEquals(1, projectModel.getSpreadsheetResultModels().size());
    }
    @Test
    @Disabled("Since the Swagger update of EPBDS-14145 a oneOf request is spread into the fields of its alternatives")
    void testOneAndAnyOfRequest() throws IOException {
        var oneOf = converter.extractProjectModel("test.converter/project/oneOfAndAnyOf/oneOfInRequest.json");
        List<SpreadsheetModel> spreadsheetModels = oneOf.getSpreadsheetResultModels();
        assertEquals(1, spreadsheetModels.size());
        var testSpreadsheet = spreadsheetModels.getFirst();
        List<InputParameter> parameters = testSpreadsheet.getParameters();
        assertEquals(1, parameters.size());
        var inputParam = parameters.getFirst();
        assertEquals("object", inputParam.getFormattedName());
        var inputParamType = inputParam.getType();
        validateTypeInfo("java.lang.Object", inputParamType.getJavaName(), "Object", inputParamType.getSimpleName());
        assertEquals(TypeInfo.Type.OBJECT, inputParamType.getType());
        assertNull(inputParam.getIn());
        var testSpreadsheetPathInfo = testSpreadsheet.getPathInfo();
        var returnType = testSpreadsheetPathInfo.getReturnType();
        validateTypeInfo("java.lang.Double", returnType.getJavaName(), "Double", returnType.getSimpleName());
        assertEquals(TypeInfo.Type.OBJECT, returnType.getType());

        var anyOf = converter.extractProjectModel("test.converter/project/oneOfAndAnyOf/anyOfInRequest.json");
        List<SpreadsheetModel> anyOfModels = anyOf.getSpreadsheetResultModels();
        assertEquals(1, anyOfModels.size());
        var anyOfSpr = anyOfModels.getFirst();
        List<InputParameter> anyOfParams = anyOfSpr.getParameters();
        assertEquals(1, anyOfParams.size());
    }

    @Test
    void testAllOfRequest() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/project/allOf/allOfInRequest.json");
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        assertEquals(4, datatypeModels.size());
        assertEquals(1, spreadsheetModels.size());

        Optional<DatatypeModel> body = datatypeModels.stream().filter(x -> x.getName().equals("Body")).findFirst();
        var isBodyPresented = body.isPresent();
        assertFalse(isBodyPresented);
        var sprModel = spreadsheetModels.getFirst();
        List<InputParameter> parameters = sprModel.getParameters();
        assertEquals(1, parameters.size());
    }

    @Test
    @Disabled("Since the Swagger update of EPBDS-14145 a oneOf request is spread into the fields of its alternatives")
    void testOneOfWithAllOf() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/oneOfWithAllOfInRequest.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(6, datatypeModels.size());
        assertEquals(1, spreadsheetModels.size());
        var testSpreadsheet = spreadsheetModels.getFirst();
        List<InputParameter> parameters = testSpreadsheet.getParameters();
        assertEquals(1, parameters.size());
        var inputParameter = parameters.getFirst();
        assertEquals("object", inputParameter.getFormattedName());
        assertNull(inputParameter.getIn());
        var type = inputParameter.getType();
        validateTypeInfo("java.lang.Object", type.getJavaName(), "Object", type.getSimpleName());
    }

    @Test
    @Disabled("Since the Swagger update of EPBDS-14145 an inline response is a datatype of its own")
    void testAllOfInResponse() throws IOException {
        // cat is used in expanding
        var projectModel = converter.extractProjectModel("test.converter/project/allOf/allOfInResponse.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(1, spreadsheetModels.size());
        assertEquals(3, datatypeModels.size());
        var spreadsheetModel = spreadsheetModels.getFirst();

        var pathInfo = spreadsheetModel.getPathInfo();
        var returnType = pathInfo.getReturnType();
        validateTypeInfo("org.openl.rules.calc.SpreadsheetResult",
                returnType.getJavaName(),
                "inline_response_200",
                returnType.getSimpleName());
        assertEquals(TypeInfo.Type.SPREADSHEET, returnType.getType());

        var spreadsheetType = spreadsheetModel.getType();
        assertEquals(SPREADSHEET_RESULT, spreadsheetType);

        List<InputParameter> parameters = spreadsheetModel.getParameters();
        var catParam = findInputParameter(parameters, "cat");
        var catType = catParam.getType();
        assertEquals(TypeInfo.Type.DATATYPE, catType.getType());
        assertTrue(datatypeModels.stream().anyMatch(dm -> dm.getName().equals(catType.getSimpleName())));

        validateParameter(parameters, "voice", "java.lang.String", "String");
    }

    @Test
    void testOneOfInResponse() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/oneOfAndAnyOf/oneOfInResponse.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(7, datatypeModels.size());
        assertEquals(1, spreadsheetModels.size());
    }

    @Test
    @Disabled("Since the Swagger update of EPBDS-14145 an inline response is a datatype of its own")
    void testExpandablePropertyInsideNonExpandableScheme() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/project/expand/expand_test.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(4, datatypeModels.size());
        assertEquals(2, spreadsheetModels.size());

        var testSpreadsheet = findSpreadsheetByName(spreadsheetModels, "test");
        List<InputParameter> testParameters = testSpreadsheet.getParameters();
        assertEquals(3, testParameters.size());

        var countParam = findInputParameter(testParameters, "count");
        assertEquals("java.lang.Integer", countParam.getType().getJavaName());

        var requestParam = findInputParameter(testParameters, "requestTest");
        assertEquals("java.lang.String", requestParam.getType().getJavaName());

        var catParamInTest = findInputParameter(testParameters, "cat");
        assertEquals("Cat", catParamInTest.getType().getJavaName());

        var oneMorePath = findSpreadsheetByName(spreadsheetModels, "oneMorePath");
        List<InputParameter> parameters = oneMorePath.getParameters();
        assertEquals(1, parameters.size());
        var catParam = parameters.getFirst();
        var catType = catParam.getType();
        assertEquals("Cat", catType.getSimpleName());
        assertEquals(TypeInfo.Type.DATATYPE, catType.getType());
        assertTrue(datatypeModels.stream().anyMatch(dt -> dt.getName().equals(catType.getSimpleName())));
    }

    @Test
    @Disabled("Since the Swagger update of EPBDS-14145 an inline response is a datatype of its own")
    void testExpandableExceedingLimit() throws IOException {
        var projectModel = converter
                .extractProjectModel("test.converter/project/expand/expand_exceeds_limit.json");
        List<SpreadsheetModel> spreadsheetModels = projectModel.getSpreadsheetResultModels();
        Set<DatatypeModel> datatypeModels = projectModel.getDatatypeModels();
        assertEquals(4, datatypeModels.size());
        assertEquals(2, spreadsheetModels.size());
    }

    @Test
    void testSimpleTypesInRequestBody() throws IOException {
        var pm = converter.extractProjectModel("test.converter/problems/simpleTypes.json");
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();

        var simpleModel = findSpreadsheetByName(spreadsheetResultModels, "myTestWithIntegerRBAJ");
        assertEquals("SpreadsheetResult", simpleModel.getType());
        List<InputParameter> parameters = simpleModel.getParameters();
        assertEquals(1, parameters.size());
        var integerParam = parameters.getFirst();
        validateTypeInfo("integer", integerParam.getFormattedName(), "Integer", integerParam.getType().getSimpleName());
        assertEquals("java.lang.Integer", integerParam.getType().getJavaName());

        var textPlainWithPrimitiveDoubleParam = findSpreadsheetByName(spreadsheetResultModels,
                "myTestWithDoubleRBTP");
        assertEquals("SpreadsheetResult", textPlainWithPrimitiveDoubleParam.getType());
        List<InputParameter> paramsPrimitive = textPlainWithPrimitiveDoubleParam.getParameters();
        assertEquals(1, paramsPrimitive.size());
        var doubleParam = paramsPrimitive.getFirst();
        validateTypeInfo("double", doubleParam.getFormattedName(), "Double", doubleParam.getType().getSimpleName());
        assertEquals("java.lang.Double", doubleParam.getType().getJavaName());

        var myTstModel = findSpreadsheetByName(spreadsheetResultModels, "myTst");
        assertEquals("Boolean", myTstModel.getType());
        List<InputParameter> myTstParams = myTstModel.getParameters();
        assertEquals(2, myTstParams.size());

        var doubleArrayParamModel = findSpreadsheetByName(spreadsheetResultModels,
                "myTestWithArrayDoubleRBTP");
        validateTypeInfo("Boolean[]",
                doubleArrayParamModel.getType(),
                "[Ljava.lang.Boolean;",
                doubleArrayParamModel.getPathInfo().getReturnType().getJavaName());
        List<InputParameter> doubleArrayParam = doubleArrayParamModel.getParameters();
        var param = doubleArrayParam.getFirst();
        validateTypeInfo("Double[]",
                param.getType().getSimpleName(),
                "[Ljava.lang.Double;",
                param.getType().getJavaName());
        assertEquals("double", param.getFormattedName());

        var longModel = findSpreadsheetByName(spreadsheetResultModels, "myTestWithLongRBTP");
        assertEquals("Long", longModel.getType());
        List<InputParameter> longParams = longModel.getParameters();
        var longParam = longParams.getFirst();
        validateTypeInfo("Long",
                longParam.getType().getSimpleName(),
                "java.lang.Long",
                longParam.getType().getJavaName());
        assertEquals("long", longParam.getFormattedName());
    }

    @Test
    void testSimpleTypesInParameters() throws IOException {
        var pm = converter.extractProjectModel("test.converter/problems/simpleTypes.json");
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();

        var testWithParams = findSpreadsheetByName(spreadsheetResultModels, "myTestWithParams");
        List<InputParameter> parametersList = testWithParams.getParameters();
        assertEquals(1, parametersList.size());
        var oneParam = parametersList.getFirst();
        validateTypeInfo("Long", oneParam.getType().getSimpleName(), "simpleId", oneParam.getFormattedName());

        var model = findSpreadsheetByName(spreadsheetResultModels, "myTestWithParams2");
        List<InputParameter> withPathParams = model.getParameters();
        assertEquals(2, withPathParams.size());
        Optional<InputParameter> pidId = withPathParams.stream()
                .filter(x -> x.getFormattedName().equals("pidId"))
                .findFirst();
        assertTrue(pidId.isPresent());
        assertEquals("Double", pidId.get().getType().getSimpleName());

        var sumParam = findInputParameter(withPathParams, "sum");
        validateTypeInfo("Float",
                sumParam.getType().getSimpleName(),
                "java.lang.Float",
                sumParam.getType().getJavaName());
    }

    @Test
    void testSettingReturnType() throws IOException {
        var pm = converter.extractProjectModel("test.converter/problems/EPBDS-10841-npe.json");
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();

        var midStepSome1Model = findSpreadsheetByName(spreadsheetResultModels, "MidStepSome1");
        List<InputParameter> midStepSome1Params = midStepSome1Model.getParameters();
        assertEquals(2, midStepSome1Params.size());
        List<StepModel> midStepSome1ModelSteps = midStepSome1Model.getSteps();
        assertEquals(6, midStepSome1ModelSteps.size());

        var middleStepSomeModel = findSpreadsheetByName(spreadsheetResultModels, "MiddleStepSome");
        assertEquals(3, middleStepSomeModel.getParameters().size());
        assertEquals(2, middleStepSomeModel.getSteps().size());

        var setStepsSomeModel = findSpreadsheetByName(spreadsheetResultModels, "SetStepSome");
        assertEquals(3, setStepsSomeModel.getParameters().size());
        assertEquals(4, setStepsSomeModel.getSteps().size());

        Optional<SpreadsheetModel> midStepSomeWithTwoParams = spreadsheetResultModels.stream()
                .filter(model -> model.getName().equals("MidStepSome") && model.getParameters().size() == 2)
                .findFirst();
        assertTrue(midStepSomeWithTwoParams.isPresent());
        var withoutParams = midStepSomeWithTwoParams.get();
        assertEquals(6, withoutParams.getSteps().size());

    }

    @Test
    void testFiltering() throws IOException {
        var pm = converter
                .extractProjectModel("test.converter/spreadsheets/EPBDS-10838_spreadsheets_filtering.json");
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();
        var mySecondSprModel = findSpreadsheetByName(spreadsheetResultModels, "MySecondSpr");
        assertEquals("SpreadsheetResultMyFirsSpr[]", mySecondSprModel.getType());

        assertFalse(pm.getDatatypeModels().stream().anyMatch(x -> x.getName().equals("MyFirsSpr")));
    }

    @Test
    void testFilteringIfArrayReturns() throws IOException {
        var pm = converter
                .extractProjectModel("test.converter/spreadsheets/EPBDS-10838_spreadsheets_filtering_second_case.json");
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();
        var firsSprModel = findSpreadsheetByName(spreadsheetResultModels, "myFirsSpr");
        assertEquals("SpreadsheetResult", firsSprModel.getType());
        List<StepModel> steps = firsSprModel.getSteps();
        assertEquals(2, steps.size());
        assertTrue(steps.stream().anyMatch(step -> step.getName().equals("Step1")));
        assertTrue(steps.stream().anyMatch(step -> step.getName().equals("Step2")));

        var secondModel = findSpreadsheetByName(spreadsheetResultModels, "MySecondSpr");
        assertEquals("SpreadsheetResultmyFirsSpr[]", secondModel.getType());
        List<StepModel> secondModelSteps = secondModel.getSteps();
        assertEquals(1, secondModelSteps.size());
        var secondModelResultStep = secondModelSteps.getFirst();
        validateTypeInfo("Result", secondModelResultStep.getName(), "MyFirsSpr[]", secondModelResultStep.getType());
        assertEquals("= new SpreadsheetResultmyFirsSpr[]{myFirsSpr(null)}", secondModelResultStep.getValue());
        assertFalse(pm.getDatatypeModels().stream().anyMatch(x -> x.getName().equals("MyFirsSpr")));

    }

    @Test
    void testGeneratedInputTypesOfPrimitiveParameters() throws IOException {
        var pm = converter.extractProjectModel(GENERATED_INPUT_TYPES);
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();

        var caseWithPrimitiveParams = findSpreadsheetByName(spreadsheetResultModels, "Case13");
        assertEquals("Integer", caseWithPrimitiveParams.getType());
        var caseWithPrimitiveParamsPathInfo = caseWithPrimitiveParams.getPathInfo();
        var caseWithPrimitiveParamsReturnType = caseWithPrimitiveParamsPathInfo.getReturnType();
        validateTypeInfo("java.lang.Integer",
                caseWithPrimitiveParamsReturnType.getJavaName(),
                "Integer",
                caseWithPrimitiveParamsReturnType.getSimpleName());
        List<InputParameter> primitiveParams = caseWithPrimitiveParams.getParameters();
        validateParameter(primitiveParams, "a", "int", "int");
        validateParameter(primitiveParams, "b", "double", "double");
        validateParameter(primitiveParams, "c", "boolean", "boolean");

        var caseWithPrimitiveParamsAndWrappedResult = findSpreadsheetByName(spreadsheetResultModels,
                "Case14");
        assertEquals("Double", caseWithPrimitiveParamsAndWrappedResult.getType());
        var wrappedReturnPathInfo = caseWithPrimitiveParamsAndWrappedResult.getPathInfo();
        var wrappedReturnType = wrappedReturnPathInfo.getReturnType();
        validateTypeInfo("java.lang.Double",
                wrappedReturnType.getJavaName(),
                "Double",
                wrappedReturnType.getSimpleName());
        List<InputParameter> primitiveParamsForWrappedReturn = caseWithPrimitiveParamsAndWrappedResult.getParameters();
        validateParameter(primitiveParamsForWrappedReturn, "a", "int", "int");
        validateParameter(primitiveParamsForWrappedReturn, "b", "double", "double");
        validateParameter(primitiveParamsForWrappedReturn, "c", "boolean", "boolean");
    }

    @Test
    void testGeneratedInputTypesOfExpandedRequest() throws IOException {
        var pm = converter.extractProjectModel(GENERATED_INPUT_TYPES);
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();

        var spreadsheetWithExpandedRequest = findSpreadsheetByName(spreadsheetResultModels, "Case23");
        assertEquals("Integer", spreadsheetWithExpandedRequest.getType());
        var sprWithExpandedRequestPathInfo = spreadsheetWithExpandedRequest.getPathInfo();
        var spreadsheetWithExpandedRequestReturnType = sprWithExpandedRequestPathInfo.getReturnType();
        assertEquals("java.lang.Integer", spreadsheetWithExpandedRequestReturnType.getJavaName());
        assertEquals("Integer", spreadsheetWithExpandedRequestReturnType.getSimpleName());
        List<InputParameter> sprWithExpandedRequestParams = spreadsheetWithExpandedRequest.getParameters();
        validateParameter(sprWithExpandedRequestParams, "a", "java.lang.Integer", "Integer");
        validateParameter(sprWithExpandedRequestParams, "b", "java.lang.Double", "Double");
        validateParameter(sprWithExpandedRequestParams, "c", "java.lang.Boolean", "Boolean");
        validateParameter(sprWithExpandedRequestParams, "d", "java.lang.Float", "Float");

        var spreadsheetWithExpandedRequestAndWrappedReturnType = findSpreadsheetByName(
                spreadsheetResultModels,
                "Case24");
        assertEquals("Double", spreadsheetWithExpandedRequestAndWrappedReturnType.getType());
        var pathInfo = spreadsheetWithExpandedRequestAndWrappedReturnType.getPathInfo();
        var returnType = pathInfo.getReturnType();
        assertEquals("java.lang.Double", returnType.getJavaName());
        assertEquals("Double", returnType.getSimpleName());
        List<InputParameter> parameters = spreadsheetWithExpandedRequestAndWrappedReturnType.getParameters();
        validateParameter(parameters, "a", "java.lang.Integer", "Integer");
        validateParameter(parameters, "b", "java.lang.Double", "Double");
        validateParameter(parameters, "c", "java.lang.Boolean", "Boolean");
        validateParameter(parameters, "d", "java.lang.Float", "Float");
    }

    @Test
    void testGeneratedInputTypesOfDatatypeAndPrimitiveParameters() throws IOException {
        var pm = converter.extractProjectModel(GENERATED_INPUT_TYPES);
        List<SpreadsheetModel> spreadsheetResultModels = pm.getSpreadsheetResultModels();

        var sprWithDataTypeAndPrimitiveRequest = findSpreadsheetByName(spreadsheetResultModels, "Case51");
        assertEquals("String", sprWithDataTypeAndPrimitiveRequest.getType());
        var sprWithDataTypeAndPrimitiveRequestPathInfo = sprWithDataTypeAndPrimitiveRequest.getPathInfo();
        var infoReturnType = sprWithDataTypeAndPrimitiveRequestPathInfo.getReturnType();
        assertEquals("java.lang.String", infoReturnType.getJavaName());
        assertEquals("String", infoReturnType.getSimpleName());
        List<InputParameter> dataTypeWithPrimitiveParams = sprWithDataTypeAndPrimitiveRequest.getParameters();
        validateParameter(dataTypeWithPrimitiveParams, "a", "java.lang.Integer", "Integer");
        validateParameter(dataTypeWithPrimitiveParams, "param", "MyTestDatatype", "MyTestDatatype");

        var sprWithDataTypeAndPrimitiveRequestOrder = findSpreadsheetByName(spreadsheetResultModels,
                "Case52");
        assertEquals("String", sprWithDataTypeAndPrimitiveRequestOrder.getType());
        var primitiveRequestOrderPathInfo = sprWithDataTypeAndPrimitiveRequestOrder.getPathInfo();
        var pathInfoReturnType = primitiveRequestOrderPathInfo.getReturnType();
        assertEquals("java.lang.String", pathInfoReturnType.getJavaName());
        assertEquals("String", pathInfoReturnType.getSimpleName());
        List<InputParameter> requestOrderParameters = sprWithDataTypeAndPrimitiveRequestOrder.getParameters();
        validateParameter(requestOrderParameters, "param", "MyTestDatatype", "MyTestDatatype");
        validateParameter(requestOrderParameters, "a", "java.lang.Integer", "Integer");
    }

    @Test
    void testGeneratedInputTypesWithRuntimeContext() throws IOException {
        var pmWithRuntimeContext = converter
                .extractProjectModel("test.converter/spreadsheets/EPBDS-10939-with-runtime-context.json");
        List<SpreadsheetModel> spreadsheetsWithRuntimeContext = pmWithRuntimeContext.getSpreadsheetResultModels();

        var caseWithPrimitivesAndRC = findSpreadsheetByName(spreadsheetsWithRuntimeContext, "Case13");
        assertEquals("Integer", caseWithPrimitivesAndRC.getType());
        var caseWithPrimitivesAndRCPathInfo = caseWithPrimitivesAndRC.getPathInfo();
        var rcPrimitivesReturnType = caseWithPrimitivesAndRCPathInfo.getReturnType();
        validateTypeInfo("java.lang.Integer",
                rcPrimitivesReturnType.getJavaName(),
                "Integer",
                rcPrimitivesReturnType.getSimpleName());
        List<InputParameter> primitiveParametersWithRC = caseWithPrimitivesAndRC.getParameters();
        validateParameter(primitiveParametersWithRC, "a", "java.lang.Integer", "Integer");
        validateParameter(primitiveParametersWithRC, "b", "java.lang.Double", "Double");
        validateParameter(primitiveParametersWithRC, "c", "java.lang.Boolean", "Boolean");

        var wrappedWithRC = findSpreadsheetByName(spreadsheetsWithRuntimeContext, "Case14");
        assertEquals("Double", wrappedWithRC.getType());
        var wrappedWithRCPathInfo = wrappedWithRC.getPathInfo();
        var wrappedRCReturnType = wrappedWithRCPathInfo.getReturnType();
        validateTypeInfo("java.lang.Double",
                wrappedRCReturnType.getJavaName(),
                "Double",
                wrappedRCReturnType.getSimpleName());
        List<InputParameter> wrappedWithRCParameters = wrappedWithRC.getParameters();
        validateParameter(wrappedWithRCParameters, "a", "java.lang.Integer", "Integer");
        validateParameter(wrappedWithRCParameters, "b", "java.lang.Double", "Double");
        validateParameter(wrappedWithRCParameters, "c", "java.lang.Boolean", "Boolean");

        var caseWithExpandedRequestAndRC = findSpreadsheetByName(spreadsheetsWithRuntimeContext, "Case23");
        List<InputParameter> paramsOfExpandedRequestWithRC = caseWithExpandedRequestAndRC.getParameters();
        validateParameter(paramsOfExpandedRequestWithRC, "a", "java.lang.Integer", "Integer");
        validateParameter(paramsOfExpandedRequestWithRC, "b", "java.lang.Double", "Double");
        validateParameter(paramsOfExpandedRequestWithRC, "c", "java.lang.Boolean", "Boolean");
        validateParameter(paramsOfExpandedRequestWithRC, "d", "java.lang.Float", "Float");

        var caseWithDTAndPrimitiveWithRC = findSpreadsheetByName(spreadsheetsWithRuntimeContext, "Case51");
        List<InputParameter> rcDatatypeAndPrimitiveParam = caseWithDTAndPrimitiveWithRC.getParameters();
        validateParameter(rcDatatypeAndPrimitiveParam, "a", "java.lang.Integer", "Integer");
        validateParameter(rcDatatypeAndPrimitiveParam, "param", "MyTestDatatype", "MyTestDatatype");
        var caseWithDTAndPrimitiveWithRCOrder = findSpreadsheetByName(spreadsheetsWithRuntimeContext,
                "Case52");
        List<InputParameter> rcDatatypeAndPrimitiveParamOrder = caseWithDTAndPrimitiveWithRCOrder.getParameters();
        validateParameter(rcDatatypeAndPrimitiveParamOrder, "a", "java.lang.Integer", "Integer");
        validateParameter(rcDatatypeAndPrimitiveParamOrder, "param", "MyTestDatatype", "MyTestDatatype");
    }

    @Test
    void testGeneratedDoubleResult() throws IOException {
        var pmWithDoubleResult = converter
                .extractProjectModel("test.converter/spreadsheets/EPBDS-10939_doubleResult.json");
        List<SpreadsheetModel> spreadsheetModels = pmWithDoubleResult.getSpreadsheetResultModels();
        assertEquals(1, spreadsheetModels.size());
        var doubleResultSprModel = spreadsheetModels.getFirst();
        assertEquals("Double", doubleResultSprModel.getType());
    }

    @Test
    void test_EPBDS_10988() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/problems/EPBDS-10988_OpenAPI.json");
        assertNotNull(projectModel);

        assertTrue(projectModel.isRuntimeContextProvided());

        assertEquals(1, projectModel.getSpreadsheetResultModels().size());
        var sprModel = projectModel.getSpreadsheetResultModels().getFirst();

        assertEquals(1, sprModel.getParameters().size());
        var param1 = sprModel.getParameters().getFirst();
        assertEquals("param1", param1.getFormattedName());
        assertEquals("java.lang.String", param1.getType().getJavaName());
        assertEquals("String", param1.getType().getSimpleName());
        assertEquals(TypeInfo.Type.OBJECT, param1.getType().getType());

        var param0 = sprModel.getPathInfo().getRuntimeContextParameter();
        assertNotNull(param0);
        assertEquals("param0", param0.getFormattedName());
        assertEquals("org.openl.rules.context.IRulesRuntimeContext", param0.getType().getJavaName());
        assertEquals("IRulesRuntimeContext", param0.getType().getSimpleName());
        assertEquals(TypeInfo.Type.RUNTIMECONTEXT, param0.getType().getType());
    }

    @Test
    void test_EPBDS_10993() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/problems/openapi_EPBDS-10993.json");
        assertNotNull(projectModel);
        assertEquals(2, projectModel.getDatatypeModels().size());
        var datatypeModel = projectModel.getDatatypeModels()
                .stream()
                .filter(x -> "MyDatatype".equals(x.getName()))
                .findFirst()
                .orElse(null);
        assertNotNull(datatypeModel);
        assertEquals(1, projectModel.getDataModels().size());
        var dataModel = projectModel.getDataModels().getFirst();
        assertEquals(datatypeModel, dataModel.getDatatypeModel());
    }

    @Test
    void test_EPBDS_10999() throws IOException {
        var projectModel = converter.extractProjectModel("test.converter/problems/openapi_EPBDS-10999.json");
        assertEquals(4, projectModel.getDatatypeModels().size());
        assertTrue(projectModel.getDatatypeModels().stream().anyMatch(dt -> "DogDatatype".equals(dt.getName())));
        assertTrue(projectModel.getDatatypeModels().stream().anyMatch(dt -> "CatDatatype".equals(dt.getName())));
        assertTrue(
                projectModel.getDatatypeModels().stream().anyMatch(dt -> "AnySpreadsheetResult".equals(dt.getName())));
        assertNotNull(projectModel);
    }

    private void validateParameter(final List<InputParameter> parameters,
                                   final String paramName,
                                   final String expectedJavaName,
                                   final String expectedSimpleName) {
        var inputParameter = findInputParameter(parameters, paramName);
        var aType = inputParameter.getType();
        validateTypeInfo(expectedJavaName, aType.getJavaName(), expectedSimpleName, aType.getSimpleName());
    }

    @Test
    void aReferenceToAnUndeclaredSchemaReadsAsObject() throws IOException {
        var pm = converter.extractProjectModel("test.converter/problems/missing_ref.json");

        var spreadsheet = findSpreadsheetByName(pm.getSpreadsheetResultModels(), "calculate");
        assertEquals("Object", spreadsheet.getType());
        assertEquals(List.of("driver Object", "amount Double"),
                spreadsheet.getParameters()
                        .stream()
                        .map(p -> p.getFormattedName() + " " + p.getType().getSimpleName())
                        .toList());
    }

    @Test
    void anArrayOfItselfReadsAsAnArrayOfObjects() throws IOException {
        var pm = converter.extractProjectModel("test.converter/problems/recursive_array.json");

        var spreadsheet = findSpreadsheetByName(pm.getSpreadsheetResultModels(), "a");
        assertEquals("Object[]", spreadsheet.getType());
        assertEquals(List.of("t Object[]", "n String"),
                spreadsheet.getParameters()
                        .stream()
                        .map(p -> p.getFormattedName() + " " + p.getType().getSimpleName())
                        .toList());
    }

    @Test
    void readsTheResultOfASuccessfulResponseListedAfterAnError() throws IOException {
        var pm = converter.extractProjectModel("test.converter/problems/created_response.json");

        var spreadsheet = findSpreadsheetByName(pm.getSpreadsheetResultModels(), "premium");
        assertEquals("Double", spreadsheet.getType());
        assertEquals("text/plain", spreadsheet.getPathInfo().getProduces());
    }

    @Test
    void readsWhereAParameterGoesWhateverTheLocale() throws IOException {
        var defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr"));
        try {
            var pm = converter.extractProjectModel("test.converter/problems/cookie_parameter.json");

            var spreadsheet = findSpreadsheetByName(pm.getSpreadsheetResultModels(), "greet");
            assertEquals(InputParameter.In.COOKIE, findInputParameter(spreadsheet.getParameters(), "session").getIn());
        } finally {
            Locale.setDefault(defaultLocale);
        }
    }

    private SpreadsheetModel findSpreadsheetByName(final List<SpreadsheetModel> spreadsheetResultModels,
                                                   final String name) {
        Optional<SpreadsheetModel> model = spreadsheetResultModels.stream()
                .filter(sprModel -> sprModel.getName().equals(name))
                .findAny();
        assertTrue(model.isPresent());
        return model.get();
    }

    private InputParameter findInputParameter(final List<InputParameter> parameters, final String cat) {
        Optional<InputParameter> catOptional = parameters.stream()
                .filter(x -> x.getFormattedName().equals(cat))
                .findFirst();
        assertTrue(catOptional.isPresent());
        return catOptional.get();
    }

    private void validateTypeInfo(String expected, String actual, String otherExpected, String otherActual) {
        assertEquals(expected, actual);
        assertEquals(otherExpected, otherActual);
    }
}
