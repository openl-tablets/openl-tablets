package org.openl.studio.projects.service.files;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FilePathsTest {

    @ParameterizedTest
    @CsvSource(value = {"rules/main.xlsx, main.xlsx", "main.xlsx, main.xlsx", "rules/, ''", "'', ''"})
    void nameIsTheLastPartOfThePath(String path, String name) {
        assertEquals(name, FilePaths.name(path));
    }

    @ParameterizedTest
    @CsvSource(value = {"rules/tests/main.xlsx, rules/tests", "main.xlsx, ''", "/main.xlsx, ''", "'', ''"})
    void parentIsThePathWithoutItsLastPart(String path, String parent) {
        assertEquals(parent, FilePaths.parent(path));
    }

    @Test
    void parentOfNoPathIsEmpty() {
        assertEquals("", FilePaths.parent(null));
    }

    @Test
    void parentFoldersAreTheFoldersOfThePathFromTheOutermostOne() {
        assertArrayEquals(new String[]{"rules", "tests"}, FilePaths.parentFolders("rules/tests/main.xlsx"));
        assertArrayEquals(new String[0], FilePaths.parentFolders("main.xlsx"));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "rules, rules/main.xlsx, main.xlsx",
            "/rules, //rules/tests/main.xlsx, tests/main.xlsx",
            "rules, rules-old/main.xlsx, rules-old/main.xlsx",
            "rules, /other/main.xlsx, other/main.xlsx",
            "rules, rules, rules",
            "'', /main.xlsx, main.xlsx"})
    void insideIsThePathFromTheFolderThatHoldsIt(String folder, String path, String inside) {
        assertEquals(inside, FilePaths.inside(folder, path));
    }

    @Test
    void joinPutsTheChildUnderTheParent() {
        assertEquals("rules/main.xlsx", FilePaths.join("rules", "main.xlsx"));
        assertEquals("main.xlsx", FilePaths.join("", "main.xlsx"));
    }

    @ParameterizedTest
    @CsvSource(value = {"///rules/, rules/", "rules, rules", "///, ''", "'', ''"})
    void stripsLeadingSlashesOnly(String value, String stripped) {
        assertEquals(stripped, FilePaths.stripLeadingSlashes(value));
    }

    @ParameterizedTest
    @CsvSource(value = {"//rules/tests//, rules/tests", "rules, rules", "/, ''", "'', ''", "a/, a"})
    void trimsSlashesOfBothEnds(String value, String trimmed) {
        assertEquals(trimmed, FilePaths.trimSlashes(value));
    }

    @Test
    void trimmingNoValueGivesAnEmptyOne() {
        assertEquals("", FilePaths.trimSlashes(null));
    }
}
