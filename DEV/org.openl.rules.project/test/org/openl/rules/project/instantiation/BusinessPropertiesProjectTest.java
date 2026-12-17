package org.openl.rules.project.instantiation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.exception.OpenLRuntimeException;
import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.enumeration.CountriesEnum;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.project.instantiation.SimpleProjectEngineFactory.SimpleProjectEngineFactoryBuilder;
import org.openl.rules.project.resolving.ProjectResolver;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.testmethod.TestUnitsResults;
import org.openl.rules.validation.properties.dimentional.DispatcherTablesBuilder;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;

/**
 * Checks that a project is compiled with the business properties of its folder and of the projects it depends on.
 *
 * <p>The projects hold two versions of one rule, of the origins Base and Deviation. The built-in priority prefers
 * the Deviation; a project that turns the rule of the origin over gets the Base.
 */
class BusinessPropertiesProjectTest {

    @TempDir
    private Path workspace;

    @BeforeEach
    void writeProjects() throws IOException {
        writeProject("shared", "");
        writeProject("main", "<dependencies><dependency><name>shared</name></dependency></dependencies>");
    }

    @Test
    void projectWithNoFolderTakesTheBuiltInProperties() throws Exception {
        var factory = factory();

        assertEquals("Deviation", greet(factory));
        assertSame(PropertyModel.builtIn(), module(factory).getPropertyModel());
    }

    @Test
    void projectTakesThePriorityOfItsFolder() throws Exception {
        write("main/business-properties/priority.conf", "min origin\n");
        var factory = factory();

        assertEquals("Base", greet(factory));
        assertNotSame(PropertyModel.builtIn(), module(factory).getPropertyModel());
    }

    @Test
    void projectTakesThePropertiesOfItsDependency() throws Exception {
        write("shared/business-properties/priority.conf", "min origin\n");
        write("shared/business-properties/channel.properties", "WEB=Web\n");
        var factory = factory();

        assertEquals("Base", greet(factory));
        assertNotNull(module(factory).getPropertyModel().dimension("channel"));
    }

    @Test
    void projectDecidesOverItsDependency() throws Exception {
        write("shared/business-properties/priority.conf", "min origin\n");
        write("main/business-properties/priority.conf", "max origin\n");

        assertEquals("Deviation", greet(factory()));
    }

    @Test
    void specificRuleOfAProjectTellsApartTheTablesNoOtherStepDoes() throws Exception {
        writeCrossedVersions();
        var crossed = factory();
        assertThrows(OpenLRuntimeException.class, () -> greetWebRetail(crossed));

        write("main/business-properties/priority.conf", "specific channel\n");
        assertEquals("channel", greetWebRetail(factory()));

        write("main/business-properties/priority.conf", "specific segment\nspecific channel\n");
        assertEquals("segment", greetWebRetail(factory()));
    }

    /**
     * Writes two versions of the rule, each of which is narrower than the other in one dimension, so neither is the
     * more specific one. Each answers the dimension it is narrower in.
     */
    private void writeCrossedVersions() throws IOException {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        write("main/business-properties/segment.properties", "RETAIL=Retail\nCORP=Corporate\n");
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeVersion(sheet, 1, "WEB", "RETAIL,CORP", "channel");
            writeVersion(sheet, 8, "WEB,AGENT", "RETAIL", "segment");
            workbook.write(output);
        }
    }

    private static void writeVersion(Sheet sheet, int row, String channel, String segment, String result) {
        var rows = new String[][]{ { "SimpleRules String greet()", "", "" },
                { "properties", "channel", channel },
                { "", "segment", segment },
                { "Result", "", "" },
                { result, "", "" } };
        for (var i = 0; i < rows.length; i++) {
            var line = sheet.createRow(row + i);
            for (var j = 0; j < rows[i].length; j++) {
                line.createCell(j + 1).setCellValue(rows[i][j]);
            }
            if (rows[i][1].isEmpty()) {
                sheet.addMergedRegion(new CellRangeAddress(row + i, row + i, 1, 3));
            }
        }
        sheet.addMergedRegion(new CellRangeAddress(row + 1, row + 2, 1, 1));
    }

    /** Calls the rule for the channel WEB and the segment RETAIL, which both versions fit. */
    private static Object greetWebRetail(SimpleProjectEngineFactory<Object> factory) throws Exception {
        var module = module(factory);
        var env = new SimpleRulesVM().getRuntimeEnv();
        var context = new DefaultRulesRuntimeContext();
        context.setValue("channel", "WEB");
        context.setValue("segment", "RETAIL");
        env.setContext(context);
        return module.getMethod("greet", IOpenClass.EMPTY).invoke(module.newInstance(env), new Object[0], env);
    }

    @Test
    void mistakeOfAFileIsAnErrorOfTheCompilation() throws Exception {
        write("main/business-properties/priority.conf", "first origin\n");

        var messages = factory().getCompiledOpenClass().getAllMessages().stream().map(OpenLMessage::getSummary).toList();

        assertTrue(messages.contains("business-properties/priority.conf:1: 'first origin' is not a rule. "
                + "A rule is 'max', 'min' or 'specific' and the name of a property."), messages::toString);
    }

    @Test
    void mistakeOfOneFileKeepsTheOtherFiles() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        write("main/business-properties/channel_fr.properties", "FAX=Fax\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        var errors = errors(factory);

        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().startsWith("business-properties/channel_fr.properties:1:"), errors::toString);
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void fileThatIsNoTextInUtf8IsAMistakeThatNamesIt() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        Files.write(workspace.resolve("main/business-properties/channel_fr.properties"),
            "~displayName=Réseau\n".getBytes(StandardCharsets.ISO_8859_1));
        Files.write(workspace.resolve("main/business-properties/diagram.png"), new byte[]{ (byte) 0x89, (byte) 0xFF });
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");

        var errors = errors(factory());

        assertEquals(List.of("business-properties/channel_fr.properties: The file is not a text in UTF-8: "
                + "save it in UTF-8."), errors);
    }

    @Test
    void byteOrderMarkOfAFileIsDropped() throws Exception {
        write("main/business-properties/channel.properties", "\uFEFFWEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
    }

    @Test
    void tableOfADependencyWithACodeTheProjectDroppedIsAnError() throws Exception {
        writeProject("main", "<dependencies><dependency><name>shared</name><autoIncluded>true</autoIncluded></dependency></dependencies>");
        write("shared/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("shared", "offer", "channel", "WEB", "AGENT");
        write("main/business-properties/channel.properties", "WEB=Web\n");
        writeWorkbook("main", "greet", "channel", "WEB", "WEB");

        var errors = errors(factory());

        assertTrue(errors.contains("Table 'offer' of a dependency holds the code 'AGENT' of the property 'channel', "
                + "which the list of values of the project does not have."), errors::toString);
    }

    @Test
    void tableOfADependencyWithAPropertyTheProjectDisabledIsAnError() throws Exception {
        writeProject("main", "<dependencies><dependency><name>shared</name><autoIncluded>true</autoIncluded></dependency></dependencies>");
        write("shared/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("shared", "offer", "channel", "WEB", "AGENT");
        write("main/business-properties/channel.properties", "@status=disabled\n");
        writeWorkbook("main", "greet", "lob", "auto", "home");

        var errors = errors(factory());

        assertTrue(errors.contains("Table 'offer' of a dependency sets the property 'channel', which the business "
                + "properties of the project do not have or disable."), errors::toString);
    }

    @Test
    void projectOverTwoDependenciesTakesTheDimensionsOfBoth() throws Exception {
        var shared = "<dependencies><dependency><name>shared</name><autoIncluded>true</autoIncluded></dependency></dependencies>";
        writeProject("line", shared);
        write("line/business-properties/lineGroup.properties", "MOTOR=Motor\nHOME=Home\n");
        writeWorkbook("line", "line", "lineGroup", "MOTOR", "HOME");
        writeProject("product", shared);
        write("product/business-properties/segment.properties", "RETAIL=Retail\nFLEET=Fleet\n");
        writeWorkbook("product", "product", "segment", "RETAIL", "FLEET");
        writeProject("main", """
                <dependencies>
                    <dependency><name>line</name><autoIncluded>true</autoIncluded></dependency>
                    <dependency><name>product</name><autoIncluded>true</autoIncluded></dependency>
                </dependencies>
                """);
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        var model = module(factory).getPropertyModel();
        assertNotNull(model.dimension("lineGroup"));
        assertNotNull(model.dimension("segment"));
    }

    @Test
    void modelOfAProjectIsKeptUntilItsFolderChanges() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var project = ProjectResolver.getInstance().resolve(workspace.resolve("main"));
        var manager = new SimpleDependencyManager(List.of(project),
            Thread.currentThread().getContextClassLoader(),
            false,
            Map.of());
        var module = AbstractDependencyManager.buildResolvedDependency(project.getModules().getFirst());
        manager.loadDependency(module);
        var model = manager.getPropertyModel(project);

        manager.reset(module);
        assertSame(model, manager.getPropertyModel(project));

        write("main/business-properties/channel.properties", "WEB=Web\n");
        manager.reset(module);
        var changed = manager.getPropertyModel(project);
        assertNotSame(model, changed);
        assertEquals(List.of("WEB"), changed.dimension("channel").codes());
        assertTrue(manager.loadDependency(module).getCompiledOpenClass().hasErrors());

        Files.write(workspace.resolve("main/business-properties/channel.properties"), new byte[]{ (byte) 0xFF });
        manager.reset(module);
        assertEquals(List.of("channel.properties: The file is not a text in UTF-8: save it in UTF-8."),
            manager.getPropertyModelMistakes(project));
        assertSame(PropertyModel.builtIn(), manager.getPropertyModel(project));
        assertSame(PropertyModel.builtIn(), manager.getPropertyModel(project));
    }

    @Test
    void propertyOfAProjectTellsTheVersionsOfATableApart() throws Exception {
        write("main/business-properties/channel.properties", "~displayName=Sales channel\nWEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void propertyOfADependencyIsTakenByTheProject() throws Exception {
        write("shared/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void testTableFillsTheAttributeOfAProjectInItsContext() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        writeTest("main", "channel", "WEB", "AGENT");
        var factory = factory(false);
        var module = module(factory);
        var env = new SimpleRulesVM().getRuntimeEnv();

        var results = (TestUnitsResults) module.getMethod("greetTest", IOpenClass.EMPTY)
            .invoke(module.newInstance(env), new Object[0], env);

        assertEquals(List.of(), errors(factory));
        assertEquals(2, results.getNumberOfTestUnits());
        assertEquals(0, results.getNumberOfFailures());
    }

    @Test
    void attributeNoProjectDeclaresIsAnErrorOfATestTable() throws Exception {
        writeWorkbook("main", "greet", "origin", "Base", "Deviation");
        writeTest("main", "channel", "Base", "Deviation");

        var errors = errors(factory(false));

        assertTrue(errors.stream().anyMatch(error -> error.contains("'channel' is not found")), errors::toString);
    }

    @Test
    void fileNameTellsThePropertyOfAProject() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeModules("%channel%", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void anyInAFileNameIsEveryCodeOfTheListOfAProject() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeModules("%channel%", "WEB", "Any");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
        assertEquals("Any", greet(factory, "AGENT"));
    }

    @Test
    void countryWideInAFileNameIsEveryCodeOfARedefinedListOfStates() throws Exception {
        write("main/business-properties/usState.properties", "NY=New York\nXX=Elsewhere\n");
        writeModules("%state%", "NY", "CW");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("NY", greet(factory, "usState", "NY"));
        assertEquals("CW", greet(factory, "usState", "XX"));
    }

    @Test
    void codeOutOfTheListInAFileNameIsAWarning() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeModules("%channel%", "WEB", "PHONE");

        var warnings = warnings(factory());

        assertEquals(List.of("""
            File 'rules-PHONE.xlsx' does not match file name pattern 'rules-%channel%'.\r
             Invalid property: channel.\r
             Message: The list of values has no code 'PHONE'."""), warnings);
    }

    @Test
    void codeOfARedefinedListInAFileNameIsNoWarning() throws Exception {
        write("main/business-properties/usState.properties", "NY=New York\nXX=Elsewhere\n");
        writeModules("%state%", "NY", "XX");
        var factory = factory();

        assertEquals(List.of(), warnings(factory));
        assertEquals(List.of(), errors(factory));
        assertEquals("XX", greet(factory, "usState", "XX"));
    }

    @Test
    void fileNameTellsThePropertyOfADependency() throws Exception {
        write("shared/business-properties/age.properties", "@type=Integer\n@from=minAge\n");
        writeModules("%minAge%", "18", "65");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("18", greet(factory, "age", 30));
    }

    @Test
    void fileNameWithAPropertyNoProjectDeclaresIsAnError() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\n");
        writeModules("%source%", "WEB", "AGENT");

        var errors = errors(factory());

        assertTrue(errors.contains("Found unsupported property 'source' in file name pattern."), errors::toString);
    }

    @Test
    void fileNameThatFitsNoPatternIsAWarning() throws Exception {
        write("main/business-properties/age.properties", "@type=Integer\n@from=minAge\n");
        writeModules("%minAge%", "18", "old");
        var factory = factory();

        var warnings = warnings(factory);

        assertTrue(warnings.contains("File 'rules-old.xlsx' does not match file name pattern 'rules-%minAge%'."),
            warnings::toString);
        assertFalse(errors(factory).contains("Found unsupported property 'minAge' in file name pattern."));
    }

    @Test
    void dispatcherTableChecksThePropertyOfAProject() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory(false);
        var module = module(factory);

        var table = (TableSyntaxNode) module.getMethod("greet", IOpenClass.EMPTY).getInfo().getSyntaxNode();
        var dispatcher = (IOpenMethod) table.getMember();
        var signature = dispatcher.getSignature();
        var arguments = new Object[signature.getNumberOfParameters()];
        for (var i = 0; i < arguments.length; i++) {
            arguments[i] = "channel".equals(signature.getParameterName(i)) ? "AGENT" : null;
        }
        var env = new SimpleRulesVM().getRuntimeEnv();

        assertEquals(List.of(), errors(factory));
        assertTrue(DispatcherTablesBuilder.isDispatcherTable(table));
        assertTrue(table.getGridTable().getCell(0, 0).getStringValue().contains("String channel"));
        assertEquals("AGENT", dispatcher.invoke(module.newInstance(env), arguments, env));
    }

    @Test
    void ruleReadsThePropertyOfAProjectItIsWrittenFor() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, "greet", "channel", "WEB", "= $properties.channel[0]");
            writeTable(sheet,
                7,
                "greet",
                "channel",
                "AGENT",
                "= $dispatchingProperties[0].channel[0] + $dispatchingProperties[1].channel[0]");
            workbook.write(output);
        }
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
        assertEquals("WEBAGENT", greet(factory, "AGENT"));
    }

    @Test
    void propertyOfADeprecatedDimensionIsAWarning() throws Exception {
        write("main/business-properties/channel.properties", "@status=deprecated\nWEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertTrue(warnings(factory).contains("Property 'channel' was deprecated. Please remove it."));
        assertEquals("AGENT", greet(factory, "AGENT"));
    }

    @Test
    void propertyOfADisabledDimensionIsAnError() throws Exception {
        write("main/business-properties/lob.properties", "@status=disabled\n");
        writeWorkbook("main", "greet", "lob", "auto", "home");

        var errors = errors(factory());

        assertTrue(errors.contains("Property 'lob' is disabled in the project. Please remove it."), errors::toString);
    }

    @Test
    void valueOutOfTheListOfAProjectIsAnErrorOfTheTable() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "PHONE");

        var errors = errors(factory());

        assertTrue(errors.stream().anyMatch(error -> error.contains("PHONE")), errors::toString);
    }

    @Test
    void valueOutOfTheListOfAProjectIsAnErrorOfATestTable() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");
        writeTest("main", "channel", "WEB", "PHONE");

        var errors = errors(factory(false));

        assertTrue(errors.stream().anyMatch(error -> error.contains("PHONE")), errors::toString);
    }

    @Test
    void listOfAProjectIsATypeOfItsRules() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, "greet", "channel", "WEB", "= first($properties.channel)");
            writeMethod(sheet, 7, "String first(Channel[] channels)", "return channels[0];");
            workbook.write(output);
        }
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("WEB", greet(factory, "WEB"));
    }

    @Test
    void ruleComparesTheCodesOfAListByTheirPlaceInIt() throws Exception {
        write("main/business-properties/tier.properties", "LOW=Low\nMEDIUM=Medium\nHIGH=High\n");
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, "greet", "tier", "HIGH,LOW,MEDIUM", "= lowest($properties.tier)");
            // As texts HIGH is before LOW and MEDIUM; in the list it is the last
            writeMethod(sheet, 7, "String lowest(Tier[] tiers)",
                "Tier lowest = tiers[0]; for (int i = 1; i < tiers.length; i++) { if (tiers[i] < lowest) { lowest = tiers[i]; } }"
                        + " return tiers[0] >= lowest && lowest <= tiers[0] && !(lowest > tiers[0]) ? lowest : null;");
            workbook.write(output);
        }
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("LOW", greet(factory, "tier", "LOW"));
    }

    @Test
    void dispatcherTableComparesTheCodesOfARangeByTheirPlaceInTheList() throws Exception {
        write("main/business-properties/tier.properties", "@from=minTier\nLOW=Low\nMEDIUM=Medium\nHIGH=High\n");
        writeWorkbook("main", "greet", "minTier", "MEDIUM", "HIGH");
        var factory = factory(false);
        var module = module(factory);

        var table = (TableSyntaxNode) module.getMethod("greet", IOpenClass.EMPTY).getInfo().getSyntaxNode();
        var dispatcher = (IOpenMethod) table.getMember();
        var signature = dispatcher.getSignature();
        var arguments = new Object[signature.getNumberOfParameters()];
        for (var i = 0; i < arguments.length; i++) {
            arguments[i] = "tier".equals(signature.getParameterName(i)) ? "MEDIUM" : null;
        }
        var env = new SimpleRulesVM().getRuntimeEnv();

        assertEquals(List.of(), errors(factory));
        // As a text HIGH is before MEDIUM, so the table that starts at HIGH would fit a call of MEDIUM as well
        assertEquals("MEDIUM", dispatcher.invoke(module.newInstance(env), arguments, env));
        assertEquals("MEDIUM", greet(factory, "tier", "MEDIUM"));
    }

    @Test
    void datatypeOfAProjectWinsOverTheNameOfAList() throws Exception {
        write("main/business-properties/channel.properties", "WEB=Web\nAGENT=Agent\n");
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, "greet", "channel", "WEB", "= name(new Channel())");
            writeMethod(sheet, 7, "String name(Channel channel)", "return \"datatype\";");
            var header = sheet.createRow(14);
            header.createCell(1).setCellValue("Datatype Channel");
            sheet.addMergedRegion(new CellRangeAddress(14, 14, 1, 2));
            var field = sheet.createRow(15);
            field.createCell(1).setCellValue("String");
            field.createCell(2).setCellValue("title");
            workbook.write(output);
        }
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("datatype", greet(factory, "WEB"));
        assertEquals(List.of("The list of values 'Channel' has no name in the rules: the name stands for the type "
                + "'org.openl.generated.beans.Channel'."), warnings(factory));
    }

    /** The list belongs to the project: its modules and the project as a whole tell the warning once. */
    @Test
    void listHiddenByAnImportedClassIsWarnedOnceForTheProject() throws Exception {
        write("main/business-properties/currency.properties", "USD=Dollar\nEUR=Euro\n");
        writeWorkbook("main", "welcome", "description", "first", "second");
        Files.move(workspace.resolve("main/rules.xlsx"), workspace.resolve("main/other.xlsx"));
        writeWorkbook("main", "greet", "description", "first", "second");

        assertEquals(List.of("The list of values 'Currency' has no name in the rules: the name stands for the type "
                + "'java.util.Currency'."), warnings(factory(false)));
    }

    @Test
    void textThatDoesNotMatchThePatternIsAnErrorOfTheTable() throws Exception {
        write("main/business-properties/product.properties", "@in=product\n@pattern=[A-Z]{2}-[0-9]{4}\n");
        writeWorkbook("main", "greet", "product", "PA-1001", "auto");

        var errors = errors(factory());

        assertEquals(List.of("Value 'auto' of the property 'product' is not valid. "
                + "It does not match the pattern '[A-Z]{2}-[0-9]{4}'."), errors);
    }

    @Test
    void errorOfAPatternGivesTheMessageOfTheProject() throws Exception {
        write("main/business-properties/product.properties", """
                @is=product
                @pattern=[A-Z]{2}-[0-9]{4}
                ~pattern.message=A product code is two letters, a dash and four digits, such as PA-1001.
                """);
        writeWorkbook("main", "greet", "product", "PA-1001", "auto");

        var errors = errors(factory());

        assertEquals(List.of("Value 'auto' of the property 'product' is not valid. "
                + "A product code is two letters, a dash and four digits, such as PA-1001."), errors);
    }

    @Test
    void textOutOfTheListOfAStringIsAnErrorOfTheTable() throws Exception {
        write("main/business-properties/lob.properties", "AUTO=Auto\nHOME=Home\n");
        writeWorkbook("main", "greet", "lob", "AUTO", "LIFE");

        var errors = errors(factory());

        assertEquals(List.of("Value 'LIFE' of the property 'lob' is not valid. Its list of values has no such code."),
            errors);
    }

    @Test
    void builtInListIsATypeNamedAfterItsDimension() throws Exception {
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, "greet", "description", "x", "= name(UsState.NY, UsStatesEnum.CA)");
            writeMethod(sheet, 7, "String name(UsStatesEnum first, UsState second)", "return first + \"-\" + second;");
            workbook.write(output);
        }
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("New York-California", greet(factory));
    }

    @Test
    void listOfAProjectReplacesABuiltInList() throws Exception {
        write("main/business-properties/country.properties", "US=United States\nXK=Kosovo\n");
        writeWorkbook("main", "greet", "country", "US", "XK");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("XK", greet(factory, "country", "XK"));
        assertEquals("US", greet(factory, "country", "US"));
        assertEquals("US", greet(factory, "country", CountriesEnum.US));
    }

    @Test
    void codeOutOfTheListOfAProjectIsAnErrorForABuiltInDimensionToo() throws Exception {
        write("main/business-properties/country.properties", "US=United States\nXK=Kosovo\n");
        writeWorkbook("main", "greet", "country", "US", "DE");

        var errors = errors(factory());

        assertTrue(errors.stream().anyMatch(error -> error.contains("DE")), errors::toString);
    }

    @Test
    void redefinedListIsTheTypeOfItsDimensionAndTheEnumKeepsItsName() throws Exception {
        write("main/business-properties/country.properties", "US=United States\nXK=Kosovo\n");
        try (var workbook = new XSSFWorkbook();
                var output = Files.newOutputStream(workspace.resolve("main/rules.xlsx"))) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, "greet", "country", "XK", "= name($properties.country, CountriesEnum.DE)");
            writeMethod(sheet, 7, "String name(Country[] codes, CountriesEnum constant)",
                "return codes[0] + \"-\" + constant.name();");
            workbook.write(output);
        }
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("XK-DE", greet(factory, "country", "XK"));
    }

    @Test
    void testTableFillsACodeOfARedefinedList() throws Exception {
        write("main/business-properties/country.properties", "US=United States\nXK=Kosovo\n");
        writeWorkbook("main", "greet", "country", "US", "XK");
        writeTest("main", "country", "US", "XK");
        var factory = factory(false);
        var module = module(factory);
        var env = new SimpleRulesVM().getRuntimeEnv();

        assertEquals(List.of(), errors(factory));
        var results = (TestUnitsResults) module.getMethod("greetTest", IOpenClass.EMPTY)
            .invoke(module.newInstance(env), new Object[0], env);
        assertEquals(2, results.getNumberOfTestUnits());
        assertEquals(0, results.getNumberOfFailures());
    }

    @Test
    void rangeAndPriorityOfCodesGoByTheirOrderInTheFile() throws Exception {
        write("main/business-properties/riskTier.properties",
            "@type=Enum\n@from=minRiskTier\nLOW=Low\nMEDIUM=Medium\nHIGH=High\n");
        write("main/business-properties/priority.conf", "max minRiskTier\n");
        writeWorkbook("main", "greet", "minRiskTier", "LOW", "HIGH");
        var factory = factory();

        assertEquals(List.of(), errors(factory));
        assertEquals("LOW", greet(factory, "riskTier", "LOW"));
        assertEquals("LOW", greet(factory, "riskTier", "MEDIUM"));
        assertEquals("HIGH", greet(factory, "riskTier", "HIGH"));
    }

    @Test
    void propertyNoProjectDeclaresIsAnError() throws Exception {
        writeWorkbook("main", "greet", "channel", "WEB", "AGENT");

        var errors = errors(factory());

        assertTrue(errors.stream().anyMatch(error -> error.contains("'channel' is not found")), errors::toString);
    }

    private static List<String> errors(SimpleProjectEngineFactory<Object> factory) throws Exception {
        return messages(factory, Severity.ERROR);
    }

    private static List<String> warnings(SimpleProjectEngineFactory<Object> factory) throws Exception {
        return messages(factory, Severity.WARN);
    }

    private static List<String> messages(SimpleProjectEngineFactory<Object> factory, Severity severity)
            throws Exception {
        return factory.getCompiledOpenClass()
            .getAllMessages()
            .stream()
            .filter(message -> message.getSeverity() == severity)
            .map(OpenLMessage::getSummary)
            .toList();
    }

    /** Calls the rule with a context of the channel. */
    private static Object greet(SimpleProjectEngineFactory<Object> factory, String channel) throws Exception {
        return greet(factory, "channel", channel);
    }

    /** Calls the rule with a context of one attribute. */
    private static Object greet(SimpleProjectEngineFactory<Object> factory, String attribute, Object value)
            throws Exception {
        var module = module(factory);
        var env = new SimpleRulesVM().getRuntimeEnv();
        var context = new DefaultRulesRuntimeContext();
        context.setValue(attribute, value);
        env.setContext(context);
        var method = module.getMethod("greet", IOpenClass.EMPTY);
        return method.invoke(module.newInstance(env), new Object[0], env);
    }

    private SimpleProjectEngineFactory<Object> factory() {
        return factory(true);
    }

    /** Test tables are compiled only when the project is not compiled for execution. */
    private SimpleProjectEngineFactory<Object> factory(boolean executionMode) {
        return new SimpleProjectEngineFactoryBuilder<>().setProject(workspace.resolve("main").toString())
            .setWorkspace(workspace.toString())
            .setExecutionMode(executionMode)
            .build();
    }

    private static String greet(SimpleProjectEngineFactory<Object> factory) throws Exception {
        var instance = factory.newInstance();
        return (String) factory.getInterfaceClass().getMethod("greet").invoke(instance);
    }

    private static XlsModuleOpenClass module(SimpleProjectEngineFactory<Object> factory) throws Exception {
        return (XlsModuleOpenClass) factory.getCompiledOpenClass().getOpenClassWithErrors();
    }

    private void writeProject(String name, String dependencies) throws IOException {
        write(name + "/rules.xml", """
                <project>
                    <name>%s</name>
                    <modules>
                        <module>
                            <name>%s-rules</name>
                            <rules-root path="rules.xlsx"/>
                        </module>
                    </modules>
                    %s
                </project>
                """.formatted(name, name, dependencies));
        writeWorkbook(name, "main".equals(name) ? "greet" : "shared", "origin", "Base", "Deviation");
    }

    /**
     * Makes the main project of one module a value: the file {@code rules-<value>.xlsx}, whose rule answers the
     * value. The property the rule is written for is told by the name of the file only.
     */
    private void writeModules(String pattern, String... values) throws IOException {
        write("main/rules.xml", """
                <project>
                    <name>main</name>
                    <modules>
                        <module>
                            <name>rules</name>
                            <rules-root path="rules-*.xlsx"/>
                        </module>
                    </modules>
                    <dependencies><dependency><name>shared</name></dependency></dependencies>
                    <properties-file-name-pattern>rules-%s</properties-file-name-pattern>
                </project>
                """.formatted(pattern));
        Files.delete(workspace.resolve("main/rules.xlsx"));
        for (var value : values) {
            try (var workbook = new XSSFWorkbook();
                    var output = Files.newOutputStream(workspace.resolve("main/rules-" + value + ".xlsx"))) {
                writeTable(workbook.createSheet("Rules"), 1, "greet", "description", value);
                workbook.write(output);
            }
        }
    }

    /** Writes two versions of a rule that differ by a property; each answers the value it is written for. */
    private void writeWorkbook(String project, String rule, String property, String first, String second)
            throws IOException {
        var file = workspace.resolve(project + "/rules.xlsx");
        try (var workbook = new XSSFWorkbook(); var output = Files.newOutputStream(file)) {
            var sheet = workbook.createSheet("Rules");
            writeTable(sheet, 1, rule, property, first);
            writeTable(sheet, 7, rule, property, second);
            workbook.write(output);
        }
    }

    /** Adds a test of the rule to the workbook of a project; each case sets one attribute of the context. */
    private void writeTest(String project, String attribute, String first, String second) throws IOException {
        var file = workspace.resolve(project + "/rules.xlsx");
        try (var workbook = new XSSFWorkbook(Files.newInputStream(file))) {
            writeTestTable(workbook.getSheetAt(0), 20, "greet", attribute, first, second);
            try (var output = Files.newOutputStream(file)) {
                workbook.write(output);
            }
        }
    }

    private static void writeTestTable(Sheet sheet, int row, String rule, String attribute, String... expected) {
        var header = sheet.createRow(row);
        header.createCell(1).setCellValue("Test " + rule + " " + rule + "Test");
        sheet.addMergedRegion(new CellRangeAddress(row, row, 1, 2));
        var rows = new String[][]{ { "_context_." + attribute, "_res_" }, { "Channel", "Result" } };
        for (var i = 0; i < rows.length + expected.length; i++) {
            var line = sheet.createRow(row + 1 + i);
            var cells = i < rows.length ? rows[i] : new String[]{ expected[i - rows.length], expected[i - rows.length] };
            line.createCell(1).setCellValue(cells[0]);
            line.createCell(2).setCellValue(cells[1]);
        }
    }

    private static void writeTable(Sheet sheet, int row, String rule, String property, String value) {
        writeTable(sheet, row, rule, property, value, value);
    }

    /** Writes a rule with one property; the rule answers the result, which may be a formula. */
    private static void writeTable(Sheet sheet, int row, String rule, String property, String value, String result) {
        var rows = new String[][]{ { "SimpleRules String " + rule + "()", "", "" },
                { "properties", property, value },
                { "Result", "", "" },
                { result, "", "" } };
        for (var i = 0; i < rows.length; i++) {
            var line = sheet.createRow(row + i);
            for (var j = 0; j < rows[i].length; j++) {
                line.createCell(j + 1).setCellValue(rows[i][j]);
            }
            if (rows[i][1].isEmpty()) {
                sheet.addMergedRegion(new CellRangeAddress(row + i, row + i, 1, 3));
            }
        }
    }

    private static void writeMethod(Sheet sheet, int row, String header, String body) {
        sheet.createRow(row).createCell(1).setCellValue("Method " + header);
        sheet.createRow(row + 1).createCell(1).setCellValue(body);
    }

    private void write(String file, String text) throws IOException {
        var path = workspace.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
}
