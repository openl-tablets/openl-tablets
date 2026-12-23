package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.validation.ValidationManager;
import org.openl.validation.ValidationResult;
import org.openl.xls.RulesCompileContext;

/**
 * Checks that the validators of the tables registered together get the tables of a module collected once, and report
 * what they report one by one.
 *
 * @author Yury Molchan
 */
class TablesValidatorTest {

    // The tables f and g give the id X1, and the table h gives the id "bad id!".
    private static final String SRC = "test/rules/validation/PropertyValueChecks.xlsx";

    private static IOpenClass module;

    @BeforeAll
    static void compile() {
        module = new RulesEngineFactory<>(SRC).getCompiledOpenClass().getOpenClassWithErrors();
    }

    @Test
    void collectsTheTablesOnceForAllValidators() {
        var first = new Recorder(List::of);
        var second = new Recorder(List::of);

        var result = TablesValidator.together(first, second).validate(module);

        assertTrue(result.getMessages().isEmpty());
        assertEquals(1, first.seen.size());
        assertEquals(3, first.seen.getFirst().length);
        assertSame(first.seen.getFirst(), second.seen.getFirst());
    }

    @Test
    void reportsTheMessagesInTheOrderOfTheValidators() {
        var first = new Recorder(() -> List.of(OpenLMessagesUtils.newWarnMessage("first")));
        var none = new Recorder(List::of);
        var last = new Recorder(() -> List.of(OpenLMessagesUtils.newErrorMessage("last")));

        var result = TablesValidator.together(first, none, last).validate(module);

        assertEquals(List.of("first", "last"), summaries(result));
    }

    @Test
    void reportsAFailedValidatorAndRunsTheOthers() {
        var failing = new Recorder(() -> {
            throw new IllegalStateException("broken");
        });
        var next = new Recorder(() -> List.of(OpenLMessagesUtils.newWarnMessage("next")));

        var result = TablesValidator.together(failing, next).validate(module);

        assertEquals(List.of("Failed to execute validator: " + Recorder.class.getTypeName()
                + ". IllegalStateException: broken", "next"), summaries(result));
    }

    @Test
    void skipsAClassThatIsNotAModuleOfRules() {
        var validator = new Recorder(() -> List.of(OpenLMessagesUtils.newWarnMessage("never")));

        var result = TablesValidator.together(validator).validate(JavaOpenClass.OBJECT);

        assertTrue(result.getMessages().isEmpty());
        assertTrue(validator.seen.isEmpty());
        assertTrue(validator.validate(JavaOpenClass.OBJECT).getMessages().isEmpty());
    }

    @Test
    void reportsWhatTheValidatorsReportOneByOne() {
        var name = new UniquePropertyValueValidator("id");
        var pattern = new RegexpPropertyValidator("id", "regexp:([a-zA-Z_][a-zA-Z0-9_]*)");
        var active = new ActivePropertyValidator();
        var oneByOne = new ArrayList<OpenLMessage>();
        for (var validator : List.of(name, pattern, active)) {
            oneByOne.addAll(validator.validate(module).getMessages());
        }

        var together = TablesValidator.together(name, pattern, active).validate(module);

        assertFalse(oneByOne.isEmpty());
        assertEquals(located(oneByOne), located(together.getMessages()));
    }

    @Test
    void theRulesContextReportsTheMessagesOfTheTableValidators() {
        var results = ValidationManager.processValidation(new RulesCompileContext(), module);

        assertEquals(List.of("Found non-unique value 'X1' for table property 'id'.",
                "Found non-unique value 'X1' for table property 'id'.",
                "Incorrect value 'bad id!' for property 'ID'"), summaries(results.getFirst()));
    }

    private static List<String> summaries(ValidationResult result) {
        return result.getMessages().stream().map(OpenLMessage::getSummary).toList();
    }

    private static List<String> located(Iterable<OpenLMessage> messages) {
        var located = new ArrayList<String>();
        messages.forEach(m -> located.add(m.getSeverity() + " " + m.getSummary() + " @ " + m.getSourceLocation()));
        return located;
    }

    /** Keeps the tables it is given and answers with the given messages. */
    private static final class Recorder extends TablesValidator {
        private final List<TableSyntaxNode[]> seen = new ArrayList<>();
        private final Supplier<List<OpenLMessage>> answer;

        private Recorder(Supplier<List<OpenLMessage>> answer) {
            this.answer = answer;
        }

        @Override
        public ValidationResult validateTables(TableSyntaxNode[] tableSyntaxNodes, IOpenClass openClass) {
            seen.add(tableSyntaxNodes);
            return new ValidationResult(answer.get());
        }
    }
}
