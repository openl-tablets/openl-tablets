package org.openl.excel.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.openl.source.impl.StringSourceCodeModule;

/**
 * @author Yury Molchan
 */
class MarkdownFolderModuleTest {

    @TempDir
    private Path temp;

    private Path folderOf(String... files) throws IOException {
        // The numbers in the name of the folder itself are no part of the order
        var folder = Files.createDirectories(temp.resolve("module 10").resolve("2"));
        for (var file : files) {
            var path = folder.resolve(file);
            Files.createDirectories(path.getParent());
            Files.writeString(path, "");
        }
        return folder;
    }

    @Test
    void readsTheMarkdownFilesByTheirPathsInTheFolderWithNumbersByValue() throws IOException {
        var folder = folderOf("rate10.md", "rate2.md", "10.md", "2.md", "Rate1.md", "notes.txt", "sub/1.md",
                "sub 2/b.MD", "sub 10/a.md");

        var files = MarkdownFolderModule.markdownFiles(folder);

        assertEquals(List.of("2.md", "10.md", "Rate1.md", "rate2.md", "rate10.md", "sub 2/b.MD", "sub 10/a.md",
                "sub/1.md"), files.stream().map(file -> folder.relativize(file).toString().replace('\\', '/')).toList());
    }

    @Test
    void namesEachFileByItsPlaceUnderTheAddressOfTheModule() throws IOException {
        var folder = folderOf("b.md", "a/rate 1.md");

        var files = MarkdownFolderModule.files(new StringSourceCodeModule("", "file:/rules/module"), folder);

        assertEquals(List.of("a/rate 1.md", "b.md"), files.stream().map(MarkdownFolderModule.ModuleFile::path).toList());
        assertEquals(List.of(folder.resolve("a/rate 1.md"), folder.resolve("b.md")),
                files.stream().map(MarkdownFolderModule.ModuleFile::file).toList());
        assertEquals("file:/rules/module/b.md", files.getLast().source().getUri());
    }
}
