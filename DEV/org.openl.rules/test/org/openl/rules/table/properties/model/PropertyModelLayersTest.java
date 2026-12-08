package org.openl.rules.table.properties.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks how the folder of a project is read over the built-in model and over the models of its dependencies.
 */
class PropertyModelLayersTest {

    private static final PropertyModel BUILT_IN = PropertyModel.builtIn();

    @Test
    void aProjectWithNoFileSharesTheModelUnderIt() {
        assertSame(BUILT_IN, over(BUILT_IN));
        assertSame(BUILT_IN, PropertyModelLoader.load(List.of(BUILT_IN, BUILT_IN), Map.of("readme.md", "text")));
    }

    @Test
    void aNewDimensionFollowsTheBuiltInOnes() {
        var model = over(BUILT_IN, "channel.properties", "WEB=Web\nAGENT=Agent\n");

        assertNotSame(BUILT_IN, model);
        assertEquals("channel", model.dimensions().getLast().name());
        assertEquals(BUILT_IN.dimensions().size() + 1, model.dimensions().size());
        assertEquals(BUILT_IN.dimension("usState"), model.dimension("usState"));
        assertEquals(BUILT_IN.priority(), model.priority());
    }

    @Test
    void aListOfTheProjectReplacesTheLowerOneAndKeepsTheSettings() {
        var model = over(BUILT_IN, "country.properties", "US=United States\nCA=Canada\n");

        var country = model.dimension("country");
        assertNotNull(country);
        assertEquals(List.of(new Value("US", "United States"), new Value("CA", "Canada")), country.values());
        assertEquals(BUILT_IN.dimension("country").properties(), country.properties());
        assertEquals(BUILT_IN.dimension("country").displayName(), country.displayName());
    }

    @Test
    void aKeyOfTheProjectReplacesTheLowerOneAndKeepsTheList() {
        var model = over(BUILT_IN, "country.properties", "~displayName=Markets\n@status=deprecated\n");

        var country = model.dimension("country");
        assertNotNull(country);
        assertEquals("Markets", country.displayName());
        assertEquals(Status.DEPRECATED, country.status());
        assertEquals(BUILT_IN.dimension("country").values(), country.values());
    }

    @Test
    void anEmptySettingOfTheProjectTakesTheLowerOneAway() {
        var shared = over(BUILT_IN, "policy.properties", "@pattern=[A-Z]{3}\n~pattern.message=Three letters\n");

        var model = over(shared, "policy.properties", "@pattern=\n~pattern.message=\n");

        var policy = model.dimension("policy");
        assertNotNull(policy);
        assertEquals("[A-Z]{3}", shared.dimension("policy").pattern().pattern());
        assertNull(policy.pattern());
        assertNull(policy.patternMessage());
    }

    @Test
    void aStringTakesAListOfValues() {
        var model = over(BUILT_IN, "lob.properties", "AUTO=Auto\nHOME=Home\n");

        var lob = model.dimension("lob");
        assertNotNull(lob);
        assertEquals(ValueType.STRING, lob.type());
        assertEquals(List.of(new Value("AUTO", "Auto"), new Value("HOME", "Home")), lob.values());
        assertEquals(Role.IN, lob.properties().getFirst().role());
        assertNull(lob.mismatch("AUTO"));
        assertEquals("Its list of values has no such code.", lob.mismatch("LIFE"));
    }

    @Test
    void aFileOfASubfolderIsAMistake() {
        var files = Map.of("channel.properties", "AGENT=Agent\n", "old/channel.properties", "");
        var layers = List.of(BUILT_IN);

        var error = assertThrows(PropertyModelException.class, () -> PropertyModelLoader.load(layers, files));

        assertEquals("old/channel.properties: A file in a subfolder is not allowed: move it up to the folder.",
            error.getMessage());
    }

    @Test
    void theRulesOfTheProjectReplaceTheLowerOnes() {
        var model = over(BUILT_IN, "priority.conf", "# The states first\nspecific state\nmax effectiveDate\n");

        assertEquals(List.of(new PriorityRule(PriorityRule.Kind.SPECIFIC, "state"),
            new PriorityRule(PriorityRule.Kind.MAX, "effectiveDate")), model.priority());
    }

    @Test
    void anEmptyListOfRulesTakesTheLowerOnesAway() {
        assertEquals(List.of(), over(BUILT_IN, "priority.conf", "# No rule\n").priority());
    }

    @Test
    void aProjectIsReadOverItsDependency() {
        var shared = over(BUILT_IN, "channel.properties", "@in=channels\n~displayName=Channel\nWEB=Web\n");

        var model = over(shared, "channel.properties", "WEB=Web\nAGENT=Agent\n");

        var channel = model.dimension("channel");
        assertNotNull(channel);
        assertEquals("channels", channel.properties().getFirst().name());
        assertEquals("Channel", channel.displayName());
        assertEquals(2, channel.values().size());
        assertEquals(1, shared.dimension("channel").values().size());
    }

    @Test
    void dependenciesThatChangeDifferentThingsAreTakenTogether() {
        var first = over(BUILT_IN, "country.properties", "US=United States\n", "channel.properties", "WEB=Web\n");
        var second = over(BUILT_IN,
            "country.properties",
            "~displayName=Markets\n",
            "priority.conf",
            "max effectiveDate\n");

        var model = PropertyModelLoader.load(List.of(first, second), Map.of());

        var country = model.dimension("country");
        assertNotNull(country);
        assertEquals(List.of(new Value("US", "United States")), country.values());
        assertEquals("Markets", country.displayName());
        assertNotNull(model.dimension("channel"));
        assertEquals(List.of(new PriorityRule(PriorityRule.Kind.MAX, "effectiveDate")), model.priority());
    }

    @Test
    void dependenciesThatAgreeAreTakenOnce() {
        var first = over(BUILT_IN, "channel.properties", "WEB=Web\n");
        var second = over(BUILT_IN, "channel.properties", "WEB=Web\n");

        var model = PropertyModelLoader.load(List.of(first, second), Map.of());

        assertEquals(first.dimension("channel"), model.dimension("channel"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            country.properties | US=United States      | CA=Canada             | country.properties: The dependencies give a different list of values: give it in this project.
            country.properties | ~displayName=Markets  | ~displayName=Lands    | country.properties: The dependencies give a different '~displayName': give it in this project.
            country.properties | @status=deprecated    | @status=disabled      | country.properties: The dependencies give a different '@status': give it in this project.
            priority.conf      | max effectiveDate     | min effectiveDate     | priority.conf: The dependencies give different rules: give the list of the rules in this project.
            """)
    void dependenciesThatDisagreeAreAMistake(String file, String one, String another, String message) {
        var first = over(BUILT_IN, file, one + "\n");
        var second = over(BUILT_IN, file, another + "\n");

        var layers = List.of(first, second);
        Map<String, String> files = Map.of();

        var error = assertThrows(PropertyModelException.class, () -> PropertyModelLoader.load(layers, files));

        assertEquals(message, error.getMessage());
    }

    @Test
    void theProjectDecidesWhereItsDependenciesDisagree() {
        var first = over(BUILT_IN, "country.properties", "US=United States\n", "priority.conf", "max effectiveDate\n");
        var second = over(BUILT_IN, "country.properties", "CA=Canada\n", "priority.conf", "min effectiveDate\n");

        var model = PropertyModelLoader.load(List.of(first, second),
            files("country.properties", "MX=Mexico\n", "priority.conf", "max origin\n"));

        assertEquals(List.of(new Value("MX", "Mexico")), model.dimension("country").values());
        assertEquals(List.of(new PriorityRule(PriorityRule.Kind.MAX, "origin")), model.priority());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            currentDate.properties | @type=Integer                  | currentDate.properties: The type cannot change from Date to Integer: the tables of a lower layer would not be read.
            country.properties     | @in=\\n@is=country             | country.properties: A dimension keeps its '@in' of a lower layer: the tables of that layer would not be read.
            origin.properties      | @label=\\n@in=origin           | origin.properties: A dimension keeps its '@label' of a lower layer: the tables of that layer would not be read.
            country.properties     | @in=state                      | country.properties: 'state' is a property of the dimension 'usState': change 'usState.properties'.
            country.properties     | @in=version                    | country.properties: 'version' is a property of OpenL and cannot be declared.
            country.properties     | @type=Date                     | country.properties: A list of values needs the type Enum or String.
            origin.properties      | @label=source                  | priority.conf: The rule 'max origin' of a lower layer does not fit the property any more: give the list of the rules.
            country_de.properties  | @status=active                 | country_de.properties:1: The setting '@status' is given in 'country.properties' only.
            country_de.properties  | XX=Nirgendwo                   | country_de.properties:1: 'XX' is not a value of 'country'.
            channel_de.properties  | WEB=Netz                       | channel_de.properties: The dimension 'channel' is not declared: add 'channel.properties'.
            """)
    void aMistakeOfALayerNamesTheFile(String file, String text, String message) {
        var content = text.replace("\\n", "\n");

        var error = assertThrows(PropertyModelException.class, () -> over(BUILT_IN, file, content));

        assertEquals(message, error.getMessage());
    }

    @Test
    void aFileOfALanguageDoesNotChangeTheModel() {
        var model = over(BUILT_IN, "country_de.properties", "~displayName=Länder\nDE=Deutschland\n");

        assertEquals(BUILT_IN.dimensions(), model.dimensions());
    }

    @Test
    void aPeriodTakesItsSecondBound() {
        var shared = over(BUILT_IN, "age.properties", "@type=Integer\n@from=minAge\n");

        var model = over(shared, "age.properties", "@to=maxAge\n");

        assertEquals(List.of("minAge", "maxAge"),
            model.dimension("age").properties().stream().map(TableProperty::name).toList());
    }

    @Test
    void languageGivesTheTextsOfADimensionAndTheNamesOfItsValues() {
        var model = over(BUILT_IN,
            "channel.properties",
            "~displayName=Channel\n~description=Where it is sold\nWEB=Web\nAGENT=Agent\n",
            "channel_pt.properties",
            "~displayName=Canal\nWEB=Rede\n",
            "channel_pt_BR.properties",
            "WEB=Internet\n");

        var portuguese = model.dimension("channel", Locale.forLanguageTag("pt"));
        var brazilian = model.dimension("channel", Locale.forLanguageTag("pt-BR"));

        assertEquals("Canal", portuguese.displayName());
        assertEquals("Canal", portuguese.properties().getFirst().displayName());
        assertEquals("Where it is sold", portuguese.description());
        assertEquals(List.of(new Value("WEB", "Rede"), new Value("AGENT", "Agent")), portuguese.values());
        assertEquals("Canal", brazilian.displayName());
        assertEquals(List.of(new Value("WEB", "Internet"), new Value("AGENT", "Agent")), brazilian.values());
        assertSame(model.dimension("channel"), model.dimension("channel", Locale.FRENCH));
        assertSame(model.dimension("channel"), model.dimension("channel", Locale.ROOT));
    }

    @Test
    void languageOfALowerLayerStaysUntilTheListIsReplaced() {
        var shared = over(BUILT_IN,
            "policy.properties",
            "@type=String\n@is=policy\n@pattern=[A-Z]+\n~pattern.message=Capital letters\n",
            "policy_fr.properties",
            "~pattern.message=Lettres capitales\n",
            "channel.properties",
            "WEB=Web\nAGENT=Agent\n",
            "channel_fr.properties",
            "~displayName=Canal\nWEB=Toile\n");

        var kept = over(shared, "channel_fr.properties", "AGENT=Courtier\n");
        var replaced = over(shared, "channel.properties", "WEB=Web\nPHONE=Phone\n");

        assertEquals("Lettres capitales", kept.dimension("policy", Locale.FRENCH).patternMessage());
        assertEquals("Capital letters", kept.dimension("policy", Locale.GERMAN).patternMessage());
        assertEquals(List.of(new Value("WEB", "Toile"), new Value("AGENT", "Courtier")),
            kept.dimension("channel", Locale.FRENCH).values());
        assertEquals("Canal", replaced.dimension("channel", Locale.FRENCH).displayName());
        assertEquals(List.of(new Value("WEB", "Web"), new Value("PHONE", "Phone")),
            replaced.dimension("channel", Locale.FRENCH).values());
    }

    @Test
    void aHigherLayerDecidesOverWhatAnotherDependencyPassesOn() {
        var base = over(BUILT_IN, "channel.properties", "~displayName=Channel\nWEB=Web\nAGENT=Agent\n",
            "priority.conf", "max effectiveDate\n");
        var changed = over(base, "channel.properties", "~displayName=Sales\nWEB=Web\n", "priority.conf",
            "min effectiveDate\n");
        var passing = over(base, "segment.properties", "RETAIL=Retail\n");

        for (var lower : List.of(List.of(changed, passing), List.of(passing, changed), List.of(base, changed))) {
            var model = PropertyModelLoader.load(lower, files("tier.properties", "@type=Integer\n"));

            assertEquals(changed.dimension("channel"), model.dimension("channel"));
            assertEquals(changed.priority(), model.priority());
        }
    }

    @Test
    void aMistakeLeavesItsFileOutAndKeepsTheOtherFiles() {
        var loaded = PropertyModelLoader.loadLeniently(List.of(BUILT_IN),
            files("channel.properties", "WEB=Web\n", "channel_fr.properties", "FAX=Fax\n", "segment.properties",
                "@type=Money\n", "segment_fr.properties", "~displayName=Segment\n", "tier.properties",
                "@type=Integer\n"));

        assertEquals(2, loaded.mistakes().size(), loaded.mistakes()::toString);
        assertEquals(List.of("WEB"), loaded.model().dimension("channel").codes());
        assertNotNull(loaded.model().dimension("tier"));
        assertNull(loaded.model().dimension("segment"));
    }

    @Test
    void foldersWithNoMistakeAreReadAsTheyAre() {
        var loaded = PropertyModelLoader.loadLeniently(List.of(BUILT_IN), files("channel.properties", "WEB=Web\n"));

        assertEquals(List.of(), loaded.mistakes());
        assertNotNull(loaded.model().dimension("channel"));
        assertSame(BUILT_IN, PropertyModelLoader.loadLeniently(List.of(BUILT_IN), Map.of()).model());
    }

    @Test
    void dependenciesThatDisagreeLeaveTheFirstOfThem() {
        var first = over(BUILT_IN, "channel.properties", "WEB=Web\n");
        var second = over(BUILT_IN, "channel.properties", "AGENT=Agent\n");

        var loaded = PropertyModelLoader.loadLeniently(List.of(first, second), files("tier.properties", "@type=Integer\n"));
        var alone = PropertyModelLoader.loadLeniently(List.of(first, second), Map.of());

        assertEquals(List.of(
            "channel.properties: The dependencies give a different list of values: give it in this project."),
            loaded.mistakes());
        assertEquals(List.of("WEB"), loaded.model().dimension("channel").codes());
        assertNotNull(loaded.model().dimension("tier"));
        assertSame(first, alone.model());
    }

    @Test
    void namesThatDifferOnlyByTheCaseAreAMistake() {
        var e = assertThrows(PropertyModelException.class,
            () -> over(BUILT_IN, "salesChannel.properties", "WEB=Web\n", "saleschannel.properties", "WEB=Web\n"));

        assertEquals("saleschannel.properties", e.getFile());
        assertEquals("saleschannel.properties: The name differs from 'salesChannel' only by the case of its letters: "
                + "one folder cannot keep both files.", e.getMessage());
    }

    @Test
    void onlyTheFilesOfTheDimensionsAndOfThePriorityAreRead() {
        assertTrue(PropertyModelLoader.isRead("channel.properties"));
        assertTrue(PropertyModelLoader.isRead("priority.conf"));
        assertFalse(PropertyModelLoader.isRead("diagram.png"));
        assertFalse(PropertyModelLoader.isRead("README.md"));
    }

    private static PropertyModel over(PropertyModel lower, String... namesAndTexts) {
        return PropertyModelLoader.load(List.of(lower), files(namesAndTexts));
    }

    private static Map<String, String> files(String... namesAndTexts) {
        var files = new LinkedHashMap<String, String>();
        for (var i = 0; i < namesAndTexts.length; i += 2) {
            files.put(namesAndTexts[i], namesAndTexts[i + 1]);
        }
        return files;
    }
}
