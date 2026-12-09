package org.openl.rules.webstudio.web.repository.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import org.openl.rules.repository.IgnoredPaths;

class RootFolderSeekerTest {

    @Test
    void test() {
        var folderNames = new HashSet<String>();
        folderNames.add("my/");
        folderNames.add("my/file.txt");
        folderNames.add("my/very_very_very_big_file_name.xml");
        folderNames.add("my/package/");
        folderNames.add("my/package/");
        folderNames.add("my/package/");
        folderNames.add("my/package/newFile.owl");
        folderNames.add("my/package/rules/");
        folderNames.add("my/package/rules/rule.xls");
        var folderExtractor = new RootFolderExtractor(folderNames, null);

        assertEquals("package/hello/", folderExtractor.extractFromRootFolder("my/package/hello/"));
        assertEquals("file.xml", folderExtractor.extractFromRootFolder("my/file.xml"));
        assertNull(folderExtractor.extractFromRootFolder("file.txt"));
        assertNull(folderExtractor.extractFromRootFolder("hello/package/hello/"));
        assertNull(folderExtractor.extractFromRootFolder(null));
    }

    @Test
    void testFilesInRootDirectory() {
        var folderNames = new HashSet<String>();
        folderNames.add("my/");
        folderNames.add("file.txt");
        folderNames.add("very_very_very_big_file_name.xml");
        folderNames.add("my/package/");
        folderNames.add("my/package/");
        folderNames.add("my/package/");
        folderNames.add("my/package/newFile.owl");
        folderNames.add("my/package/rules/");
        folderNames.add("my/package/rules/rule.xls");
        var folderExtractor = new RootFolderExtractor(folderNames, null);

        assertEquals("my/package/hello/", folderExtractor.extractFromRootFolder("my/package/hello/"));
        assertEquals("my/file.xml", folderExtractor.extractFromRootFolder("my/file.xml"));
        assertEquals("file.txt", folderExtractor.extractFromRootFolder("file.txt"));
        assertEquals("hello/package/hello/", folderExtractor.extractFromRootFolder("hello/package/hello/"));
        assertNull(folderExtractor.extractFromRootFolder(null));
    }

    @Test
    void takesTheRootFolderTheFilterKeepsWhenAnIgnoredFolderSortsFirst() {
        // A ZIP archive made by macOS: the resource forks sort before a project folder named in lower case.
        var folderNames = new TreeSet<>(List.of("__MACOSX/",
                "__MACOSX/rating/",
                "__MACOSX/rating/._Main.xlsx",
                "rating/",
                "rating/Main.xlsx",
                "rating/rules.xml"));
        var ignoredPaths = IgnoredPaths.of("**/__MACOSX/**, **/._*");
        var folderExtractor = new RootFolderExtractor(folderNames, path -> !ignoredPaths.matches(path));

        assertEquals("rules.xml", folderExtractor.extractFromRootFolder("rating/rules.xml"));
        assertEquals("Main.xlsx", folderExtractor.extractFromRootFolder("rating/Main.xlsx"));
        assertNull(folderExtractor.extractFromRootFolder("__MACOSX/rating/._Main.xlsx"));
    }

}
