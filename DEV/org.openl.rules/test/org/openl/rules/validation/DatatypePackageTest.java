package org.openl.rules.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.lang.model.SourceVersion;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.openl.message.OpenLMessage;
import org.openl.rules.runtime.RulesEngineFactory;
import org.openl.rules.table.constraints.RegexpValueConstraint;
import org.openl.rules.table.properties.def.TablePropertyDefinitionUtils;

/**
 * Checks that the package of generated classes is a name Java code can refer to.
 *
 * @author Yury Molchan
 */
class DatatypePackageTest {

    // Reserved is in the package org.enum.beans, Allowed in org.record.enumeration.
    private static final String SRC = "test/rules/validation/DatatypePackage";

    // The words of JLS 3.9: the reserved ones, the literals, and the contextual ones, which a name may use.
    private static final List<String> WORDS = List.of("abstract", "assert", "boolean", "break", "byte", "case",
            "catch", "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends",
            "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "native", "new", "package", "private", "protected", "public", "return", "short",
            "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try",
            "void", "volatile", "while", "_", "true", "false", "null", "exports", "module", "open", "opens",
            "permits", "provides", "record", "requires", "sealed", "to", "transitive", "uses", "var", "when", "with",
            "yield");

    static Stream<String> names() {
        var words = WORDS.stream()
                .flatMap(word -> Stream.of(word, "org." + word, word + ".beans", "org." + word + ".beans",
                        word + "s", "my" + word, word + "_"));
        var others = Stream.of("org.openl.generated.beans", "_x", "__", "a1.b2", "my-pkg", "1abc", "org.",
                ".org", "org..beans", "org. beans", "");
        return Stream.concat(words, others);
    }

    @ParameterizedTest
    @MethodSource("names")
    void acceptsTheNamesJavaAccepts(String name) {
        for (var property : List.of("datatypePackage", "spreadsheetResultPackage")) {
            var regexp = RegexpValueConstraint.regexpOf(TablePropertyDefinitionUtils.getPropertyByName(property)
                    .getConstraints());
            assertEquals(SourceVersion.isName(name), Pattern.compile(regexp).matcher(name).matches(),
                    property + ": " + name);
        }
    }

    @Test
    void refusesAReservedWordInThePackage() {
        var messages = new RulesEngineFactory<>(SRC).getCompiledOpenClass()
                .getAllMessages()
                .stream()
                .filter(OpenLMessage::isError)
                .map(m -> m.getSeverity() + " " + m.getSummary())
                .toList();
        assertEquals(List.of("ERROR Incorrect value 'org.enum.beans' for property 'Datatype Package'"), messages);
    }
}
