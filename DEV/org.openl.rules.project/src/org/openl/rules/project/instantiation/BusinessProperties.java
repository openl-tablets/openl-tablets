package org.openl.rules.project.instantiation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the files of the business properties of a project: the folder {@code business-properties} beside
 * {@code rules.xml}.
 *
 * @author Yury Molchan
 */
final class BusinessProperties {

    static final String FOLDER = "business-properties";

    private BusinessProperties() {
    }

    /**
     * Reads the files of the folder.
     *
     * <p>A file of a subfolder is given by its path in the folder, such as {@code old/channel.properties}, with no
     * text: such a file is a mistake the reading of the files reports.
     *
     * @param projectFolder the folder of the project; it may be a folder of an archive
     * @return the text of each file by its name, in the order of the names; empty when the project has no folder
     */
    static Map<String, String> read(Path projectFolder) {
        var folder = projectFolder.resolve(FOLDER);
        var files = new TreeMap<String, String>();
        if (!Files.isDirectory(folder)) {
            return files;
        }
        try (var paths = Files.walk(folder)) {
            for (var path : paths.filter(Files::isRegularFile).toList()) {
                var relative = folder.relativize(path);
                var name = relative.toString().replace(relative.getFileSystem().getSeparator(), "/");
                files.put(name, relative.getNameCount() == 1 ? Files.readString(path) : "");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }
}
