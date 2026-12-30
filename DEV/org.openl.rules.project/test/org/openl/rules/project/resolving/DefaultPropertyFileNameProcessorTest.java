package org.openl.rules.project.resolving;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junitpioneer.jupiter.DefaultLocale;

import org.openl.rules.enumeration.CurrenciesEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;

class DefaultPropertyFileNameProcessorTest {

    private final SimpleDateFormat dateFormat = new SimpleDateFormat("ddMMyyyy");

    @Test
    void unknownPropertyTest() {
        try {
            new DefaultPropertiesFileNameProcessor("%unknownProperty%");
        } catch (InvalidFileNamePatternException e) {
            assertEquals("Found unsupported property 'unknownProperty' in file name pattern.", e.getMessage());
            return;
        }
        fail();
    }

    @Test
    void lobTest() throws Exception {
        var props = new DefaultPropertiesFileNameProcessor(
                "%lob%-%nature%-%state%-%effectiveDate:yyyy-MM-dd%-%startRequestDate:yyyy-MM-dd%")
                .process("AL-BL-CL-GL-NY-2018-07-01-2018-05-03");
        assertArrayEquals(new String[]{"AL"}, props.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, props.getState());
        assertEquals("BL-CL-GL", props.getNature());
        assertEquals(date(2018, 7, 1), props.getEffectiveDate());
        assertEquals(date(2018, 5, 3), props.getStartRequestDate());

        props = new DefaultPropertiesFileNameProcessor(
                "%lob%-%nature%-%state%-%effectiveDate:yyyyMMdd%-%startRequestDate:yyyyMMdd%")
                .process("AL,BL-CL,GL-DE,OH-20180701-20170621");
        assertArrayEquals(new String[]{"AL", "BL"}, props.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.DE, UsStatesEnum.OH}, props.getState());
        assertEquals("CL,GL", props.getNature());
        assertEquals(date(2018, 7, 1), props.getEffectiveDate());
        assertEquals(date(2017, 6, 21), props.getStartRequestDate());

        props = new DefaultPropertiesFileNameProcessor(
                "%lob%-%state%-%effectiveDate:ddMMyyyy%-%startRequestDate:ddMMyyyy%")
                .process("AL,BL-CL,GL-CA-20072019-21062020");
        assertArrayEquals(new String[]{"AL", "BL-CL", "GL"}, props.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.CA}, props.getState());
        assertNull(props.getNature());
        assertEquals(date(2019, 7, 20), props.getEffectiveDate());
        assertEquals(date(2020, 6, 21), props.getStartRequestDate());
    }

    @Test
    void testPatternProperty_with_lob_array() throws NoMatchFileNameException,
            InvalidFileNamePatternException,
            ParseException {

        var properties = new DefaultPropertiesFileNameProcessor(
                ".*-%lob%-%effectiveDate:ddMMyyyy%-%startRequestDate:ddMMyyyy%")
                .process("rules/Project-PMT,CMT-01012017-01012018.ext");

        assertArrayEquals(new String[]{"CMT", "PMT"}, properties.getLob());

        assertEquals(dateFormat.parse("01012017"), properties.getEffectiveDate());
        assertEquals(dateFormat.parse("01012018"), properties.getStartRequestDate());
    }

    @Test
    void testPatternProperty_with_currencies_array() throws NoMatchFileNameException,
            InvalidFileNamePatternException,
            ParseException {

        var properties = new DefaultPropertiesFileNameProcessor(
                ".*-%lob%-%effectiveDate:ddMMyyyy%-%startRequestDate:ddMMyyyy%-%currency%")
                .process("Project-PMT,CMT-01012017-01012018-EUR,UAH.xlsx");

        assertArrayEquals(new String[]{"CMT", "PMT"}, properties.getLob());
        assertArrayEquals(new CurrenciesEnum[]{CurrenciesEnum.EUR, CurrenciesEnum.UAH}, properties.getCurrency());

        assertEquals(dateFormat.parse("01012017"), properties.getEffectiveDate());
        assertEquals(dateFormat.parse("01012018"), properties.getStartRequestDate());
    }

    @Test
    void testPatternProperty_with_unknownEnumValue_array() {
        assertThrows(NoMatchFileNameException.class, () -> new DefaultPropertiesFileNameProcessor(
                ".*-%lob%-%effectiveDate:ddMMyyyy%-%startRequestDate:ddMMyyyy%-%currency%")
                .process("Project-PMT,CMT-01012017-01012018-EUR,DEFAULT,UAH.xlsx"));
    }

    @Test
    void testPatternProperty_date_with_dots() throws Exception {
        var properties = new DefaultPropertiesFileNameProcessor("%lob%-%effectiveDate:dd.MM.yyyy%")
                .process("AUTO-20.06.2014");

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertEquals(date(2014, 6, 20), properties.getEffectiveDate());
    }

    @Test
    void testPatternProperty_date_separator() throws NoMatchFileNameException,
            InvalidFileNamePatternException,
            ParseException {

        var properties = new DefaultPropertiesFileNameProcessor(
                "%lob%-%state%-%startRequestDate:yyyy-MM-dd%").process("path/to.rules/AUTO-FL-2016-01-01");

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.FL}, properties.getState());

        assertEquals(dateFormat.parse("01012016"), properties.getStartRequestDate());
    }

    @Test
    void manyWildcardsKeepTheLastMatchingSuffix() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("*a*a*a*a*a*a*a*a*-%lob%-%state%");
        var properties = processor.process("rules/" + "a".repeat(50) + "-OLD-AUTO-NY.xlsx");

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, properties.getState());
    }

    @Test
    void wildcardsAndTextPropertiesKeepWholeCodePoints() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("*%lob%*");
        assertArrayEquals(new String[]{"😺"}, processor.process("rules/A😺").getLob());
    }

    @Test
    void aVariableWidthPrefixLeavesRoomForTheProperty() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("D\\d{1,4}%lob%");
        assertArrayEquals(new String[]{"4"}, processor.process("D1234").getLob());
    }

    @Test
    void dateFormatCanIncludeFolderSeparators() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("%effectiveDate:yyyy/MM/dd%");
        assertEquals(date(2026, 12, 30), processor.process("rules/2026/12/30.xlsx").getEffectiveDate());
    }

    @Test
    void repeatedFolderWildcardsKeepTheLastMatchingFolder() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("/**/%lob%/**/%state%");
        var properties = processor.process("old/AUTO/NY.xlsx");
        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, properties.getState());
    }

    @Test
    @DefaultLocale("en-US")
    void readsMonthNames() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("*-%effectiveDate:dd-MMM-yyyy%");
        assertEquals(date(2025, 6, 23), processor.process("Rates-23-Jun-2025.xlsx").getEffectiveDate());
    }

    @Test
    void aBooleanPropertyCanPrecedeTheExtensionWildcard() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("*/%active%.*");
        assertEquals(Boolean.TRUE, processor.process("rules/true.xlsx").getActive());
    }

    @Test
    void reportsAnInvalidDateFormatInThePropertyReference() {
        var error = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("%effectiveDate:yyyy-QQ%"));
        assertEquals("Invalid file name pattern at: %effectiveDate:yyyy-QQ%.", error.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\w{0,}a", "\\w{1,40}", "a{0,}"})
    void adjacentRepetitionsRejectAMissingSuffixPromptly(String part) throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor(part.repeat(6) + "-%state%");
        assertTimeout(Duration.ofSeconds(1), () -> assertNotMatch(processor, "a".repeat(50) + ".xlsx"));
        var properties = processor.process("a".repeat(50) + "-NY.xlsx");
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, properties.getState());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            a{0,}a{2}%lob%       | aaaaAUTO | AUTO
            a{0,}b%lob%          | bAUTO    | AUTO
            a{1,2}%lob%          | aaaAUTO  | aAUTO
            ?{2}%lob%            | 😺😺AUTO | AUTO
            .{2}%lob%            | ..AUTO   | AUTO
            \\p{L}{2}%lob%        | ЯaAUTO   | AUTO
            \\w{0,2147483647}%lob% | abc      | c
            """)
    void countsCharactersAndKeepsTheLongestMatchingPrefix(String pattern, String path, String lob) throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor(pattern);
        assertArrayEquals(new String[]{lob}, processor.process(path).getLob());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            \\pL{2}           ; ab
            \\PN{2}           ; ab
            \\uD83D\\uDE3A{2} ; 😺😺
            \\0141{2}         ; aa
            \\\\X{2}          ; \\XX
            \\Qaa\\E{2}       ; aaa
            \\Q😺\\E{2}       ; 😺😺
            \\Q\\1\\E{2}      ; \\11
            \\Q|\\E{2}        ; ||
            \\|{2}            ; ||
            """)
    void repeatsTheLastCompleteCharacter(String prefix, String name) throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("/" + prefix + "-%state%");
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, processor.process(name + "-NY.xlsx").getState());
        assertNotMatch(processor, name + name + "-NY.xlsx");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\X{2}", "\\R{1,2}", "\\b{0,}", "\\B{2}", "\\A{2}", "\\G{2}", "\\Z{2}", "\\z{2}"})
    void rejectsCountedExpressionsThatDoNotConsumeOneCodePoint(String expression) {
        var error = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("/" + expression + "-%state%"));
        assertTrue(error.getMessage().contains("exactly one Unicode code point"));
    }

    @Test
    void uncountedEscapesCanConsumeSeveralCodePoints() throws Exception {
        var grapheme = new DefaultPropertiesFileNameProcessor("/\\X-%state%");
        var accent = "e\u0301";
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, grapheme.process(accent + "-NY.xlsx").getState());
        assertNotMatch(grapheme, accent + accent + "-NY.xlsx");

        var lineBreak = new DefaultPropertiesFileNameProcessor("/\\R-%state%");
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, lineBreak.process("\r\n-NY.xlsx").getState());
    }

    @Test
    void rejectsAlternationWhenReadingThePattern() {
        var error = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("/A|AB-%state%"));
        assertTrue(error.getMessage().contains("Alternation is not supported"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\Q\\E{2}", "a{", "a{,2}", "a{2}{3}", "a{2147483648}"})
    void rejectsMalformedRepetitions(String pattern) {
        assertThrows(InvalidFileNamePatternException.class, () -> new DefaultPropertiesFileNameProcessor(pattern));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/%lob%_\\1", "/%lob%_\\1{2}", "/%lob%_\\k<lob>"})
    void rejectsBackReferencesWhenReadingThePattern(String pattern) {
        var error = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor(pattern));
        assertTrue(error.getMessage().contains("Backreferences are not supported"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/%lob%_\\\\1", "/%lob%_\\Q\\1\\E"})
    void aLiteralBackslashBeforeADigitIsNotAReference(String pattern) throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor(pattern);
        assertArrayEquals(new String[]{"AUTO"}, processor.process("AUTO_\\1.xlsx").getLob());
    }

    @Test
    void questionMarkCannotSplitASupplementaryCharacter() throws Exception {
        var processor = new DefaultPropertiesFileNameProcessor("/%lob%?");
        assertNotMatch(processor, "😺");
        assertArrayEquals(new String[]{"A"}, processor.process("A😺").getLob());
    }

    @Test
    void wordBoundariesSeeTheCharactersOnBothSidesOfAProperty() throws Exception {
        var boundary = new DefaultPropertiesFileNameProcessor("/%lob%\\bX");
        assertNotMatch(boundary, "AUTOX.xlsx");
        assertArrayEquals(new String[]{"AUTO-"}, boundary.process("AUTO-X.xlsx").getLob());

        var inside = new DefaultPropertiesFileNameProcessor("/%lob%\\BX");
        assertArrayEquals(new String[]{"AUTO"}, inside.process("AUTOX.xlsx").getLob());
        assertNotMatch(inside, "AUTO-X.xlsx");

        assertNotMatch(new DefaultPropertiesFileNameProcessor("/AUTO\\b%lob%"), "AUTOX.xlsx");
        assertNotMatch(new DefaultPropertiesFileNameProcessor("/%lob%\\AX"), "AUTOX.xlsx");
    }

    @Test
    void rejectsInvalidRepetitionRange() {
        var error = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("D\\d{4,2}-%state%"));
        assertTrue(error.getMessage().startsWith("Invalid file name pattern at: "));
    }

    @Test
    void testMultiPatterns0() throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        PropertiesFileNameProcessor processor = PropertiesFileNameProcessorBuilder
                .buildDefault("%lob%-%state%-%startRequestDate%", "AUTO-%lob%-%startRequestDate%");
        var properties = processor.process("AUTO-CW-20160101.xlsx");

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(UsStatesEnum.values(), properties.getState());

        assertEquals(dateFormat.parse("01012016"), properties.getStartRequestDate());
    }

    @Test
    void testMultiPatterns() throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        PropertiesFileNameProcessor processor = PropertiesFileNameProcessorBuilder
                .buildDefault("%lob%-%state%-%startRequestDate%", "AUTO-%lob%-%startRequestDate%");
        var properties = processor.process("AUTO-Any-20160101");

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(UsStatesEnum.values(), properties.getState());

        assertEquals(dateFormat.parse("01012016"), properties.getStartRequestDate());
    }

    @Test
    void testMultiPatterns1() throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        PropertiesFileNameProcessor processor = PropertiesFileNameProcessorBuilder
                .buildDefault("%lob%-%state%-%startRequestDate%", "AUTO-%lob%-%startRequestDate%");
        var properties = processor.process("AUTO-FL,ME-20160101.xlsx");

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.FL, UsStatesEnum.ME}, properties.getState());

        assertEquals(dateFormat.parse("01012016"), properties.getStartRequestDate());
    }

    @Test
    void testMultiPatterns2() throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        PropertiesFileNameProcessor processor = PropertiesFileNameProcessorBuilder
                .buildDefault("%lob%-%state%-%startRequestDate%", "AUTO-%lob%-%startRequestDate%");
        var properties = processor.process("path.to/rules/AUTO-PMT-20160101.xlsx");

        assertArrayEquals(new String[]{"PMT"}, properties.getLob());
        assertArrayEquals(null, properties.getState());

        assertEquals(dateFormat.parse("01012016"), properties.getStartRequestDate());
    }

    @Test
    void testMultiPatterns3() throws InvalidFileNamePatternException {
        PropertiesFileNameProcessor processor = PropertiesFileNameProcessorBuilder
                .buildDefault("%lob%-%state%-%startRequestDate%", "AUTO-%lob%-%startRequestDate%");
        var e = assertThrows(NoMatchFileNameException.class, () -> processor.process("path.to/rules/Tests.xlsx"));
        assertEquals(
                "File 'path.to/rules/Tests.xlsx' does not match file name pattern 'AUTO-%lob%-%startRequestDate%'.",
                e.getMessage());
    }

    @Test
    void testPropertyGroupsWrongDatePattern() throws InvalidFileNamePatternException {
        var processor = new DefaultPropertiesFileNameProcessor(
                "%lob%-%state%-%effectiveDate,startRequestDate:ddMMyyyy%");
        var e = assertThrows(NoMatchFileNameException.class, () -> processor.process("AUTO-FL,ME-20160101.ext"));
        assertEquals(
                "File 'AUTO-FL,ME-20160101.ext' does not match file name pattern '%lob%-%state%-%effectiveDate,startRequestDate:ddMMyyyy%'.\r\n Invalid property: effectiveDate.\r\n Message: Failed to parse a date '20160101'..",
                e.getMessage());
    }

    @Test
    void testPropertyGroupsNegative() {
        var e = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("%lob%-%state%-%effectiveDate,lob%"));
        assertEquals("Property 'lob' is declared in pattern '%lob%-%state%-%effectiveDate,lob%' several times.",
                e.getMessage());

        e = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("%lob,nature%-%state%-%effectiveDate%"));
        assertEquals("Incompatible properties in the group: [lob, nature].", e.getMessage());

        e = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("%lob%-%state,lang%-%effectiveDate%"));
        assertEquals("Incompatible properties in the group: [state, lang].", e.getMessage());

        e = assertThrows(InvalidFileNamePatternException.class,
                () -> new DefaultPropertiesFileNameProcessor("%lob%-%state,foo%-%effectiveDate%"));
        assertEquals("Found unsupported property 'foo' in file name pattern.", e.getMessage());
    }

    @Test
    void testPropertyGroups() throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        var properties = new DefaultPropertiesFileNameProcessor(
                "%lob%-%state%-%effectiveDate,startRequestDate%").process("AUTO-FL,ME-20160101.xlsx");
        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.FL, UsStatesEnum.ME}, properties.getState());
        var date = dateFormat.parse("01012016");
        assertEquals(date, properties.getStartRequestDate());
        assertEquals(date, properties.getEffectiveDate());
    }

    @Test
    void testPropertyGroups1() throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        var properties = new DefaultPropertiesFileNameProcessor(
                "%lob%-%state%-%effectiveDate,startRequestDate:ddMMyyyy%").process("AUTO-FL,ME-01012016");
        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.FL, UsStatesEnum.ME}, properties.getState());
        var date = dateFormat.parse("01012016");
        assertEquals(date, properties.getStartRequestDate());
        assertEquals(date, properties.getEffectiveDate());
    }

    @ParameterizedTest(name = "{0} matches {1}")
    @CsvSource(delimiter = '|', textBlock = """
            %lob%-%state%-%startRequestDate%                 | AUTO-NY-20200712
            %lob%-%state%-%startRequestDate%                 | AUTO-NY-20200712.xlsx
            %lob%-%state%-%startRequestDate%                 | rules/AUTO-NY-20200712
            %lob%-%state%-%startRequestDate%                 | rules/AUTO-NY-20200712.ext
            %lob%-%state%-%startRequestDate%                 | rules/AUTO/AUTO-NY-20200712
            %lob%-%state%-%startRequestDate%                 | rules/AUTO/AUTO-NY-20200712.txt
            %lob%/%state%/*%startRequestDate%                | AUTO/NY/UP.20200712
            %lob%/%state%/*%startRequestDate%                | AUTO/NY/UP-20200712
            %lob%/%state%/*%startRequestDate%                | AUTO/NY/UP.20200712.ext
            %lob%/%state%/*%startRequestDate%                | AUTO/NY/UP-20200712.ext
            %lob%/%state%/*%startRequestDate%                | rules/AUTO/NY/UP.20200712
            %lob%/%state%/*%startRequestDate%                | rules/AUTO/NY/UP-20200712
            %lob%/%state%/*%startRequestDate%                | rules/AUTO/NY/UP.20200712.ext
            %lob%/%state%/*%startRequestDate%                | rules/AUTO/NY/UP-20200712.ext
            /%lob%/%state%/*%startRequestDate%               | AUTO/NY/UP.20200712
            /%lob%/%state%/**/*%startRequestDate%            | AUTO/NY/UP.20200712
            /%lob%/%state%/??.%startRequestDate%             | AUTO/NY/UP.20200712
            /%lob%/%state%/**/??.%startRequestDate%          | AUTO/NY/UP.20200712
            /%lob%/*/%state%/*%startRequestDate%             | AUTO/AL/NY/UP.20200712
            /%lob%/**/%state%/*%startRequestDate%            | AUTO/AL/AL/NY/UP.20200712
            /%lob%/**/%state%/*%startRequestDate%            | AUTO/AL/NY/UP.20200712
            /%lob%/**/%state%/*%startRequestDate%            | AUTO/NY/UP.20200712
            /%lob%/UP/**/%state%/*%startRequestDate%         | AUTO/UP/NY/20200712.xlsx
            /*/UP/**/%lob%-%state%/%startRequestDate%        | AUTO/UP/AUTO-NY/20200712.xlsx
            /*/UP/**/%lob%-%state%/%startRequestDate%        | AUTO/UP/DOWN/AUTO-NY/20200712.xlsx
            /*/UP/**/%lob%-%state%/%startRequestDate%        | AUTO/UP/DOWN/Any/AUTO-NY/20200712.xlsx
            /**/UP/**/%lob%-%state%/%startRequestDate%       | UP/AUTO-NY/20200712.xlsx
            /**/UP/**/%lob%-%state%/%startRequestDate%       | DOWN/UP/DOWN/AUTO-NY/20200712.xlsx
            /**/UP/**/%lob%-%state%/%startRequestDate%       | Any/DOWN/UP/Any2/DOWN/AUTO-NY/20200712.xlsx
            /?/UP/**/%lob%-%state%/%startRequestDate%        | A/UP/AUTO-NY/20200712.xlsx
            /?/UP/**/%lob%-%state%/%startRequestDate%        | Я/UP/DOWN/AUTO-NY/20200712.xlsx
            /?/UP/**/%lob%-%state%/%startRequestDate%        | $/UP/Any/DOWN/AUTO-NY/20200712.xlsx
            /./UP$/**/%lob%-%state%/%startRequestDate%       | ./UP$/AUTO-NY/20200712.xlsx
            /./UP+/**/%lob%-%state%/%startRequestDate%       | ./UP+/DOWN/AUTO-NY/20200712.xlsx
            /./UP-/**/%lob%-%state%/%startRequestDate%       | ./UP-/Any/DOWN/AUTO-NY/20200712.xlsx
            /./UP^/**/%lob%-%state%/%startRequestDate%       | ./UP^/Any/DOWN/AUTO-NY/20200712
            /./UP(/**/%lob%-%state%/%startRequestDate%       | ./UP(/Any/DOWN/AUTO-NY/20200712
            /./UP)/**/%lob%-%state%/%startRequestDate%       | ./UP)/Any/DOWN/AUTO-NY/20200712
            /./(UP)/**/%lob%-%state%/%startRequestDate%      | ./(UP)/Any/DOWN/AUTO-NY/20200712
            /./[UP]+/**/%lob%-%state%/%startRequestDate%     | ./[UP]+/Any/DOWN/AUTO-NY/20200712
            /./U()P/**/%lob%-%state%/%startRequestDate%      | ./U()P/Any/DOWN/AUTO-NY/20200712
            /./U(%lob%)P/**/*-%state%/%startRequestDate%     | ./U(AUTO)P/Any/DOWN/AUTO-NY/20200712
            /./(U/tur/P)/**/%lob%-%state%/%startRequestDate% | ./(U/tur/P)/Any/DOWN/AUTO-NY/20200712
            /./(U/**/P)/**/%lob%-%state%/%startRequestDate%  | ./(U/t/u/r/P)/Any/DOWN/AUTO-NY/20200712
            """)
    void testFolder(String pattern, String fileName)
            throws NoMatchFileNameException, InvalidFileNamePatternException, ParseException {
        assertMatch(new DefaultPropertiesFileNameProcessor(pattern), fileName);
    }

    @ParameterizedTest(name = "{0} does not match {1}")
    @CsvSource(delimiter = '|', textBlock = """
            %lob%-%state%-%startRequestDate%                 | AUTO--20200712
            %lob%-%state%-%startRequestDate%                 | AUTO-NY-20200712/test
            %lob%-%state%-%startRequestDate%                 | AUTO-NY-20200712/test.xlsx
            %lob%-%state%-%startRequestDate%                 | AUTO/-NY-20200712
            %lob%-%state%-%startRequestDate%                 | AUTO-/NY-20200712
            %lob%/%state%/*%startRequestDate%                | AUTO/NY-20200712
            %lob%/%state%/*%startRequestDate%                | AUTO/ALNY/20200712
            %lob%/%state%/*%startRequestDate%                | AUTO/NY/UP/20200712.ext
            %lob%/%state%/*%startRequestDate%                | AUTO/NY/UP-/20200712.ext
            /%lob%/%state%/*%startRequestDate%               | rules/AUTO/NY/UP.20200712
            /%lob%/%state%/*/*%startRequestDate%             | rules/AUTO/NY/UP.20200712
            test/%lob%/%state%/*%startRequestDate%           | rules/AUTO/NY/UP.20200712
            les/%lob%/%state%/*%startRequestDate%            | rules/AUTO/NY/UP.20200712
            rules/%lob%/%state%/*%startRequestDate%          | les/AUTO/NY/UP.20200712
            /%lob%/%state%/**/*%startRequestDate%            | rules/AUTO/NY/UP.20200712
            /%lob%/%state%/**/...%startRequestDate%          | AUTO/NY/UP.20200712
            /%lob%/%state%/?.%startRequestDate%              | AUTO/NY/UP.20200712
            /*/UP/**/%lob%-%state%/%startRequestDate%        | AUTO/UPS/UP/AUTO-NY/20200712.xlsx
            /*/UP/**/%lob%-%state%/%startRequestDate%        | AUTO/UPS/UP/DOWN/AUTO-NY/20200712.xlsx
            /*/UP/**/%lob%-%state%/%startRequestDate%        | AUTO/UPS/UP/DOWN/Any/AUTO-NY/20200712.xlsx
            /**/UP/**/%lob%-%state%/%startRequestDate%       | UPS/AUTO-NY/20200712.xlsx
            /**/UP/**/%lob%-%state%/%startRequestDate%       | DOWN/UPS/DOWN/AUTO-NY/20200712.xlsx
            /**/UP/**/%lob%-%state%/%startRequestDate%       | Any/DOWN/UPS/Any2/DOWN/AUTO-NY/20200712.xlsx
            /?/UP/**/%lob%-%state%/%startRequestDate%        | UP/AUTO-NY/20200712.xlsx
            /?/UP/**/%lob%-%state%/%startRequestDate%        | UP/DOWN/AUTO-NY/20200712.xlsx
            /?/UP/**/%lob%-%state%/%startRequestDate%        | UP/Any/DOWN/AUTO-NY/20200712.xlsx
            /./UP/**/%lob%-%state%/%startRequestDate%        | A/UP/AUTO-NY/20200712.xlsx
            /./UP/**/%lob%-%state%/%startRequestDate%        | Я/UP/DOWN/AUTO-NY/20200712.xlsx
            /./UP/**/%lob%-%state%/%startRequestDate%        | $/UP/Any/DOWN/AUTO-NY/20200712.xlsx
            /./UP(/**/%lob%-%state%/%startRequestDate%       | ./UP((/Any/DOWN/AUTO-NY/20200712
            /./UP)/**/%lob%-%state%/%startRequestDate%       | ./UP))/Any/DOWN/AUTO-NY/20200712
            /./(UP)/**/%lob%-%state%/%startRequestDate%      | ./((UP))/Any/DOWN/AUTO-NY/20200712
            /./[UP]+/**/%lob%-%state%/%startRequestDate%     | ./UP/Any/DOWN/AUTO-NY/20200712
            /./U()P/**/%lob%-%state%/%startRequestDate%      | ./UP/Any/DOWN/AUTO-NY/20200712
            /./U(%lob%)P/**/*-%state%/%startRequestDate%     | ./UAUTOP/Any/DOWN/AUTO-NY/20200712
            /./(U/tur/P)/**/%lob%-%state%/%startRequestDate% | ./U/tur/P/Any/DOWN/AUTO-NY/20200712
            /./(U/**/P)/**/%lob%-%state%/%startRequestDate%  | ./U/t/u/r/P/Any/DOWN/AUTO-NY/20200712
            """)
    void testFolderNoMatch(String pattern, String fileName) throws InvalidFileNamePatternException {
        assertNotMatch(new DefaultPropertiesFileNameProcessor(pattern), fileName);
    }

    @Test
    void testRegexp() throws InvalidFileNamePatternException, NoMatchFileNameException, ParseException {

        assertMatch(new DefaultPropertiesFileNameProcessor(".*-%lob%-%state%-%startRequestDate%"),
                "D1234-AUTO-NY-20200712.xlsx");
        assertMatch(new DefaultPropertiesFileNameProcessor("D.*-%lob%-%state%-%startRequestDate%"),
                "D1234-AUTO-NY-20200712.xlsx");
        assertMatch(new DefaultPropertiesFileNameProcessor("D\\d\\d\\d\\d-%lob%-%state%-%startRequestDate%"),
                "D1234-AUTO-NY-20200712.xls");
        assertMatch(new DefaultPropertiesFileNameProcessor("D\\d{4}-%lob%-%state%-%startRequestDate%"),
                "D1234-AUTO-NY-20200712.xlsx");

        assertNotMatch(new DefaultPropertiesFileNameProcessor("D.*-%lob%-%state%-%startRequestDate%"),
                "E12345-AUTO-NY-20200712.xls");
        assertNotMatch(new DefaultPropertiesFileNameProcessor(".*-%lob%-%state%-%startRequestDate%"),
                "AUTO-NY-20200712.xls");
        assertNotMatch(new DefaultPropertiesFileNameProcessor("D\\d\\d\\d\\d-%lob%-%state%-%startRequestDate%"),
                "D124-AUTO-NY-20200712.xls");
        assertNotMatch(new DefaultPropertiesFileNameProcessor("D\\d\\d\\d\\d-%lob%-%state%-%startRequestDate%"),
                "D12345-AUTO-NY-20200712.xls");
        assertNotMatch(new DefaultPropertiesFileNameProcessor("D\\d{4}-%lob%-%state%-%startRequestDate%"),
                "D123-AUTO-NY-20200712.xls");
        assertNotMatch(new DefaultPropertiesFileNameProcessor("D\\d{4}-%lob%-%state%-%startRequestDate%"),
                "D12345-AUTO-NY-20200712.xls");
    }

    private void assertNotMatch(DefaultPropertiesFileNameProcessor processor, String file) {
        var exc = assertThrows(NoMatchFileNameException.class, () -> processor.process(file));
        assertTrue(exc.getMessage().startsWith("File '" + file + "' does not match file name pattern"));
    }

    private void assertMatch(DefaultPropertiesFileNameProcessor processor,
                             String fileName) throws NoMatchFileNameException, ParseException {
        var properties = processor.process(fileName);

        assertArrayEquals(new String[]{"AUTO"}, properties.getLob());
        assertArrayEquals(new UsStatesEnum[]{UsStatesEnum.NY}, properties.getState());
        assertEquals(dateFormat.parse("12072020"), properties.getStartRequestDate());
    }


    @Test
    void businessPropertiesOfAProjectAreReadByTheirTypes() throws Exception {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "WEB=Web\nAGENT=Agent\nPHONE=Phone\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n");
        files.put("signed.properties", "@type=Date\n@to=signedBefore\n");
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
        var definitions = PropertyDefinitions.of(model);

        var processor = new DefaultPropertiesFileNameProcessor("%channel%_%minAge%_%signedBefore:yyyy-MM-dd%_%lob%",
            definitions);
        var properties = processor.process("WEB,AGENT_18_2026-12-04_auto.xlsx");

        assertArrayEquals(new String[]{ "AGENT", "WEB" }, (String[]) properties.getPropertyValue("channel"));
        assertEquals(18, properties.getPropertyValue("minAge"));
        assertEquals("2026-12-04",
            new SimpleDateFormat("yyyy-MM-dd").format((Date) properties.getPropertyValue("signedBefore")));
        assertArrayEquals(new String[]{ "auto" }, properties.getLob());
        assertEquals(Set.of("channel", "minAge", "signedBefore", "lob"),
            properties.getAllDimensionalProperties().keySet());
        assertThrows(NoMatchFileNameException.class, () -> processor.process("WEB_old_2026-12-04_auto.xlsx"));
        assertArrayEquals(new String[]{ "AGENT", "PHONE", "WEB" },
            (String[]) processor.process("Any_18_2026-12-04_auto.xlsx").getPropertyValue("channel"));
        assertThrows(NoMatchFileNameException.class, () -> processor.process("WEB,FAX_18_2026-12-04_auto.xlsx"));
        assertThrows(InvalidFileNamePatternException.class,
            () -> new DefaultPropertiesFileNameProcessor("%channel%"));
    }

    private static Date date(int year, int month, int day) {
        return Date.from(LocalDate.of(year, month, day).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
