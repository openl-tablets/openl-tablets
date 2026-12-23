package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.rules.binding.RecursiveOpenMethodPreBinder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.types.java.JavaOpenClass;

/**
 * A step read from a generic {@code SpreadsheetResult} is found by the name of the step, in the Spreadsheet tables
 * that have it, as a search through every Spreadsheet of the module finds it.
 *
 * @author Yury Molchan
 */
class SpreadsheetStepsTest {

    private XlsModuleOpenClass module;
    private SpreadsheetResultOpenClass generic;

    private static void spreadsheet(Path project, String header, String... steps) throws IOException {
        var rows = new StringBuilder();
        for (var i = 0; i < steps.length; i += 2) {
            rows.append("| %s | `= %s` |%n".formatted(steps[i], steps[i + 1]));
        }
        var name = header.substring(header.lastIndexOf(' ', header.indexOf('(')) + 1, header.indexOf('('));
        Files.writeString(project.resolve(name + ".md"), """
            ---
            table: Spreadsheet %s
            ---

            | Step | Value |
            |------|-------|
            %s""".formatted(header, rows));
    }

    @BeforeEach
    void compile(@TempDir Path project) throws IOException {
        spreadsheet(project, "SpreadsheetResult car(Double base)", "Base", "base", "Premium", "$Base * 2");
        spreadsheet(project, "SpreadsheetResult home(Integer rooms)", "Premium", "rooms * 100", "Tax", "\"none\"");
        spreadsheet(project, "SpreadsheetResult life(Integer age)", "Rate", "age", "Risk", "home(age)");
        spreadsheet(project, "SpreadsheetResult pet(String kind)", "Risk", "car(1.0)", "Kind", "kind");
        spreadsheet(project, "SpreadsheetResult quote(SpreadsheetResult policy)",
                "Total", "policy.$Premium",
                "Insured", "policy.$Risk",
                "Note", "policy.$Tax");
        var compiled = new RulesEngineFactory<>(project.toString()).getCompiledOpenClass();
        assertFalse(compiled.hasErrors(), () -> compiled.getAllMessages().toString());
        module = (XlsModuleOpenClass) compiled.getOpenClass();
        generic = module.getSpreadsheetResultOpenClassWithResolvedFieldTypes();
    }

    private CustomSpreadsheetResultOpenClass type(String table) {
        return (CustomSpreadsheetResultOpenClass) module.findType("SpreadsheetResult" + table);
    }

    private static Set<IOpenClass> declaringTypes(IOpenField step) {
        return Set.of(assertInstanceOf(CustomSpreadsheetResultField.class, step).getDeclaringClasses());
    }

    /** The types a search through every Spreadsheet of the module finds the step in. */
    private Set<IOpenClass> typesHaving(String step, boolean strictMatch) {
        return spreadsheets().stream()
                .filter(type -> type.getField(step, strictMatch) != null)
                .collect(Collectors.toSet());
    }

    private static void addStep(CustomSpreadsheetResultOpenClass type, String name, IOpenClass stepType) {
        type.addField(new CustomSpreadsheetResultField(type, name, stepType));
    }

    /** Adds the result type of a Spreadsheet that has no table to bind. */
    private CustomSpreadsheetResultOpenClass addBoat() {
        var boat = new CustomSpreadsheetResultOpenClass("SpreadsheetResultboat", module, true);
        module.addType(boat);
        return boat;
    }

    private List<CustomSpreadsheetResultOpenClass> lookup(SpreadsheetSteps steps, String step) {
        var types = new ArrayList<CustomSpreadsheetResultOpenClass>();
        var lookup = steps.lookup(step);
        for (var type = lookup.next(); type != null; type = lookup.next()) {
            types.add(type);
        }
        return types;
    }

    @Test
    void aStepOfOneSpreadsheetHasItsType() {
        var tax = generic.getField("$Tax", true);

        assertSame(JavaOpenClass.STRING, tax.getType());
        assertEquals(Set.of(type("home")), declaringTypes(tax));
        assertSame(JavaOpenClass.STRING, type("quote").getField("$Note").getType());
    }

    @Test
    void aStepOfDifferentTypesIsMergedIntoTheWidestOfThem() {
        var premium = generic.getField("$Premium", true);

        assertInstanceOf(CastingCustomSpreadsheetResultField.class, premium);
        assertEquals(Double.class, premium.getType().getInstanceClass());
        assertEquals(Set.of(type("car"), type("home")), declaringTypes(premium));
        assertEquals(Double.class, type("quote").getField("$Total").getType().getInstanceClass());
    }

    @Test
    void aStepHoldingResultsOfDifferentSpreadsheetsIsMergedIntoTheTypeCombiningThem() {
        var risk = generic.getField("$Risk", true);

        var combined = assertInstanceOf(CombinedSpreadsheetResultOpenClass.class, risk.getType());
        assertEquals(Set.of(type("car"), type("home")), Set.copyOf(combined.getCombinedTypes()));
        assertEquals(Set.of(type("life"), type("pet")), declaringTypes(risk));
    }

    @Test
    void everyStepIsFoundInTheTypesASearchThroughAllOfThemFinds() {
        for (var step : List.of("$Base", "$Premium", "$Tax", "$Rate", "$Risk", "$Kind", "$Total", "$Note")) {
            assertEquals(typesHaving(step, true), declaringTypes(generic.getField(step, true)), step);
            var anyCase = step.toUpperCase();
            assertEquals(typesHaving(anyCase, false), declaringTypes(generic.getField(anyCase, false)), anyCase);
        }
        assertNull(generic.getField("$PREMIUM", true));
        assertNull(generic.getField("$Missing", true));
        assertNull(generic.getField("$Missing", false));
    }

    @Test
    void aStepAddedAfterAFirstLookupIsFound() {
        assertNull(generic.getField("$Late", true));
        assertNull(generic.getField("$late", false));

        var car = type("car");
        addStep(car, "$Late", JavaOpenClass.STRING);

        var late = generic.getField("$Late", true);
        assertSame(JavaOpenClass.STRING, late.getType());
        assertEquals(Set.of(car), declaringTypes(late));
        assertSame(late, generic.getField("$Late", true));
        assertEquals(Set.of(car), declaringTypes(generic.getField("$late", false)));
        assertNull(generic.getField("$LATE", true));
    }

    @Test
    void aStepWithSpacesIsFoundInAnyCaseWithoutThem() {
        var car = type("car");
        addStep(car, "$Late Step", JavaOpenClass.STRING);

        assertEquals(Set.of(car), declaringTypes(generic.getField("$Late Step", true)));
        assertEquals(Set.of(car), declaringTypes(generic.getField("$lateSTEP", false)));
        assertNull(generic.getField("$LateStep", true));
    }

    @Test
    void aStepOfATypeAddedAfterAFirstLookupIsFound() {
        assertNull(generic.getField("$Late", true));

        var boat = addBoat();
        addStep(boat, "$Late", JavaOpenClass.STRING);
        addStep(boat, "$Premium", JavaOpenClass.STRING);
        var home = type("home");
        addStep(home, "$Late", JavaOpenClass.INT);

        assertEquals(Set.of(boat, home), declaringTypes(generic.getField("$Late", true)));
        assertEquals(Set.of(type("car"), home, boat), declaringTypes(generic.getField("$Premium", false)));
    }

    private List<CustomSpreadsheetResultOpenClass> spreadsheets() {
        return module.getTypes()
                .stream()
                .filter(type -> type instanceof CustomSpreadsheetResultOpenClass spreadsheet && spreadsheet
                        .isSpreadsheet())
                .map(CustomSpreadsheetResultOpenClass.class::cast)
                .toList();
    }

    @Test
    void aLookupGivesTheTypesHavingTheStepInTheOrderOfTheModule() {
        var steps = generic.getSteps();

        assertEquals(spreadsheets().stream().filter(typesHaving("$Premium", true)::contains).toList(),
                lookup(steps, "$premium"));
        assertEquals(List.of(), lookup(steps, "$Missing"));
    }

    @Test
    void aLookupGivesATypeThatGetsTheStepMeanwhile() {
        var steps = generic.getSteps();
        var first = spreadsheets().getFirst();
        var last = spreadsheets().getLast();
        addStep(first, "$Late", JavaOpenClass.STRING);

        var lookup = steps.lookup("$Late");
        assertSame(first, lookup.next());
        // a type after the given one is given, a type before it and the given one are not
        addStep(last, "$Late", JavaOpenClass.STRING);
        addStep(last, "$LATE", JavaOpenClass.STRING);
        addStep(first, "$LATE", JavaOpenClass.STRING);
        assertSame(last, lookup.next());
        assertNull(lookup.next());
    }

    @Test
    void aLookupGivesATypeThatGetsATableToBindAfterItWasFoundBound() {
        var steps = generic.getSteps();
        var boat = addBoat();
        assertEquals(List.of(), lookup(steps, "$Missing"));

        var table = mock(RecursiveOpenMethodPreBinder.class);
        when(table.isSpreadsheetWithCustomSpreadsheetResult()).thenReturn(true);
        when(table.getName()).thenReturn("boat");
        when(table.getTableSyntaxNode()).thenReturn(mock(TableSyntaxNode.class));
        module.getRulesModuleBindingContext().addBinderMethod(mock(OpenMethodHeader.class), table);

        // the steps of the table are not known until it is bound, so the type is asked for any step
        assertEquals(List.of(boat), lookup(steps, "$Missing"));
    }

    @Test
    void noStepIsKeptOnceTheModuleIsCompiledToBeExecutedOnly() {
        var steps = generic.getSteps();
        assertEquals(2, lookup(steps, "$Premium").size());

        generic.clearForExecutionMode();
        addStep(type("car"), "$Late", JavaOpenClass.STRING);

        assertEquals(List.of(), lookup(steps, "$Premium"));
        assertEquals(List.of(), lookup(steps, "$Late"));
    }
}
