package org.openl.rules.table.properties.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PropertyModelLoaderTest {

    private static final Set<String> RESERVED = Set.of("version", "description");

    @Test
    void valuesAloneAreAnEnumWhoseTablePropertyListsThem() {
        var channel = load("channel.properties", """
                ~displayName=Sales Channel
                ~description=Sales channel(s) the table is used for
                AGENT=Agent
                BROKER
                DIRECT=  Direct sales
                """).dimension("channel");

        assertNotNull(channel);
        assertEquals(ValueType.ENUM, channel.type());
        assertEquals(List.of(new Value("AGENT", "Agent"),
            new Value("BROKER", "BROKER"),
            new Value("DIRECT", "Direct sales")), channel.values());
        assertEquals(List.of(new TableProperty("channel",
            Role.IN,
            "Sales Channel",
            "Sales channel(s) the table is used for")), channel.properties());
        assertEquals(Status.ACTIVE, channel.status());
        assertFalse(channel.isLabel());
    }

    @Test
    void noValueAndNoSettingIsALabelOfFreeText() {
        var label = load("sourceDocument.properties", "~displayName=Source Document\n").dimension("sourceDocument");

        assertNotNull(label);
        assertEquals(ValueType.STRING, label.type());
        assertTrue(label.isLabel());
        assertEquals("Source Document", label.properties().getFirst().displayName());
        assertNull(label.description());
    }

    @Test
    void anEmptyFileIsALabelNamedAsTheFile() {
        var label = load("ticket.properties", "").dimension("ticket");

        assertNotNull(label);
        assertEquals("ticket", label.displayName());
        assertEquals(new TableProperty("ticket", Role.LABEL, "ticket", null), label.properties().getFirst());
    }

    @Test
    void aRangeOfAnEnumTakesItsTextsByTheSetting() {
        var tier = load("riskTier.properties", """
                @from=minRiskTier
                @to=maxRiskTier
                @status=deprecated
                ~displayName=Risk Tier
                ~description=The tier of the insured
                ~from.displayName=Lowest Tier
                ~to.description=The highest tier the table is for
                LOW=Low
                HIGH=High
                """).dimension("riskTier");

        assertNotNull(tier);
        assertEquals(Status.DEPRECATED, tier.status());
        assertEquals(new TableProperty("minRiskTier", Role.FROM, "Lowest Tier", "The tier of the insured"),
            tier.property(Role.FROM));
        assertEquals(new TableProperty("maxRiskTier", Role.TO, "Risk Tier", "The highest tier the table is for"),
            tier.property(Role.TO));
    }

    @Test
    void aPatternComesWithItsMessage() {
        var code = load("productCode.properties", """
                @type=String
                @in=productCode
                @pattern=[A-Z]{2}-[0-9]{4}
                ~pattern.message=Two letters, a dash and four digits
                """).dimension("productCode");

        assertNotNull(code);
        assertEquals("[A-Z]{2}-[0-9]{4}", code.pattern().pattern());
        assertEquals("Two letters, a dash and four digits", code.patternMessage());
    }

    @Test
    void anEmptySettingIsTheDefault() {
        var model = load("age.properties", """
                @type=Integer
                @is=age
                @status=
                @pattern=
                ~description=
                """);

        var age = model.dimension("age");
        assertNotNull(age);
        assertEquals(ValueType.INTEGER, age.type());
        assertEquals(Status.ACTIVE, age.status());
        assertNull(age.pattern());
        assertNull(age.description());
        assertEquals(Role.IS, age.properties().getFirst().role());
    }

    @Test
    void anotherExtensionIsNotRead() {
        var model = load("README.md", "@type=Nothing");

        assertTrue(model.dimensions().isEmpty());
        assertTrue(model.priority().isEmpty());
    }

    @Test
    void thePriorityKeepsItsOrderAndSkipsCommentsAndEmptyLines() {
        var model = PropertyModelLoader.load(files("state.properties", "CA=California\n", "since.properties", """
                @type=Date
                @from=since
                """, "priority.conf", """
                # the narrowest first
                specific state

                  max   since
                """), RESERVED);

        assertEquals(List.of(new PriorityRule(PriorityRule.Kind.SPECIFIC, "state"),
            new PriorityRule(PriorityRule.Kind.MAX, "since")), model.priority());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            channel.properties   | @match=contains                 | channel.properties:1: The key '@match' is unknown.
            channel.properties   | ~title=Channel                  | channel.properties:1: The key '~title' is unknown.
            channel.properties   | ~label.displayName=Channel      | channel.properties:1: The key '~label.displayName' is unknown.
            channel.properties   | A=1\\nA=2                       | channel.properties:2: The value 'A' is given twice.
            channel.properties   | @type=Enum\\n@type=String       | channel.properties:2: The key '@type' is given twice.
            channel.properties   | @type=Boolean                   | channel.properties:1: 'Boolean' is not a type. The types are Date, Integer, String and Enum.
            channel.properties   | @type=Enum                      | channel.properties: An Enum needs a list of values.
            channel.properties   | @type=Date\\nA=1                | channel.properties: A list of values needs the type Enum or String.
            channel.properties   | @type=String\\n@from=since      | channel.properties:2: '@from' does not fit the type of the dimension.
            channel.properties   | @type=Date\\n@in=dates          | channel.properties:2: '@in' does not fit the type of the dimension.
            channel.properties   | @in=a\\n@is=b\\nA=1             | channel.properties:1: A dimension has '@from' and '@to', or one of '@in', '@is' and '@label', and no other mix.
            channel.properties   | @from=a\\n@to=a\\nA=1           | channel.properties:2: '@from' and '@to' name one property 'a'.
            channel.properties   | @in=Channels\\nA=1              | channel.properties:1: 'Channels' is not a name: a name is in lower camel case, as 'salesChannel'.
            Channel.properties   | A=1                             | Channel.properties:1: 'Channel' is not a name: a name is in lower camel case, as 'salesChannel'.
            channel.properties   | ~to.displayName=End\\nA=1       | channel.properties:1: The text '~to.displayName' is for '@to', which the dimension does not have.
            channel.properties   | @pattern=[A-Z]+\\nA=1           | channel.properties:1: '@pattern' is for a String with no list of values.
            channel.properties   | @type=Integer\\n@pattern=1      | channel.properties:2: '@pattern' is for a String with no list of values.
            channel.properties   | @pattern=[A-Z                   | channel.properties:1: '[A-Z' is not a regular expression: Unclosed character class
            channel.properties   | ~pattern.message=Wrong          | channel.properties:1: '~pattern.message' needs a '@pattern'.
            channel.properties   | @status=off                     | channel.properties:1: 'off' is not a status. The statuses are active, deprecated and disabled.
            channel.properties   | A,B=1                           | channel.properties:1: 'A,B' is not a code: a code is a text with no comma.
            locale.properties    | US=English                      | locale.properties: 'locale' is an attribute of the engine.
            channel.properties   | @in=version\\nA=1               | channel.properties: 'version' is a property of OpenL and cannot be declared.
            """)
    void aMistakeNamesTheFileAndTheLine(String file, String text, String message) {
        var content = text.replace("\\n", "\n");

        var error = assertThrows(PropertyModelException.class, () -> load(file, content));

        assertEquals(message, error.getMessage());
    }

    @Test
    void aTablePropertyIsTakenOnce() {
        var files = files("usState.properties", "@in=state\nCA=California\n", "state.properties", "CA=California\n");

        var error = assertThrows(PropertyModelException.class, () -> PropertyModelLoader.load(files, RESERVED));

        assertEquals("state.properties: 'state' is a property of the dimension 'usState': change 'usState.properties'.",
            error.getMessage());
    }

    @Test
    void aFileIsNotNamedAsATablePropertyOfAnotherOne() {
        var files = files("state.properties",
            "@in=states\nCA=California\n",
            "usState.properties",
            "@in=state\nCA=California\n");

        var error = assertThrows(PropertyModelException.class, () -> PropertyModelLoader.load(files, RESERVED));

        assertEquals("state.properties: 'state' is a property of the dimension 'usState': change 'usState.properties'.",
            error.getMessage());
    }

    @Test
    void twoDimensionsDoNotShareATableProperty() {
        var files = files("usState.properties",
            "@in=state\nCA=California\n",
            "caProvince.properties",
            "@in=state\nON=Ontario\n");

        var error = assertThrows(PropertyModelException.class, () -> PropertyModelLoader.load(files, RESERVED));

        assertEquals(
            "caProvince.properties: 'state' is a property of the dimension 'usState': change 'usState.properties'.",
            error.getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            latest since            | priority.conf:1: 'latest since' is not a rule. A rule is 'max', 'min' or 'specific' and the name of a property.
            max                     | priority.conf:1: 'max' is not a rule. A rule is 'max', 'min' or 'specific' and the name of a property.
            max until               | priority.conf:1: The property 'until' does not exist.
            specific since          | priority.conf:1: 'specific' needs a property that lists values, and 'since' does not.
            max since\\nmin since   | priority.conf:2: The property 'since' is named by two rules.
            """)
    void aMistakeOfThePriorityNamesItsLine(String text, String message) {
        var files = files("since.properties", "@type=Date\n@from=since\n", "priority.conf", text.replace("\\n", "\n"));

        var error = assertThrows(PropertyModelException.class, () -> PropertyModelLoader.load(files, RESERVED));

        assertEquals(message, error.getMessage());
    }

    private static PropertyModel load(String file, String text) {
        return PropertyModelLoader.load(files(file, text), RESERVED);
    }

    private static Map<String, String> files(String... namesAndTexts) {
        var files = new LinkedHashMap<String, String>();
        for (var i = 0; i < namesAndTexts.length; i += 2) {
            files.put(namesAndTexts[i], namesAndTexts[i + 1]);
        }
        return files;
    }
}
