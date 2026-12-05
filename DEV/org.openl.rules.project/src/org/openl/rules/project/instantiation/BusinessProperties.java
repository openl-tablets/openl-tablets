package org.openl.rules.project.instantiation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;

/**
 * Reads the files of the business properties of a project: the folder {@code business-properties} beside
 * {@code rules.xml}.
 *
 * @author Yury Molchan
 */
public final class BusinessProperties {

    /** The name of the folder of the business properties of a project. */
    public static final String FOLDER = "business-properties";

    private BusinessProperties() {
    }

    /**
     * The business properties the folder of a project declares, over the built-in ones. The properties of the
     * projects it depends on are not among them: those are known to the compilation of the project only.
     *
     * @param projectFolder the folder of the project
     * @throws org.openl.rules.table.properties.model.PropertyModelException when a file has a mistake
     */
    public static PropertyModel own(Path projectFolder) {
        var files = read(projectFolder);
        return files.isEmpty() ? PropertyModel.builtIn()
                : PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
    }

    /**
     * Reads the files of the folder.
     *
     * <p>Only the files of the dimensions and the file of the priority are read. A file of another extension, such
     * as a {@code README.md} or a picture, is documentation: it is left out.
     *
     * <p>A file of a subfolder is given by its path in the folder, such as {@code old/channel.properties}, with no
     * text: such a file is a mistake the reading of the files reports.
     *
     * <p>A byte order mark at the start of a file is dropped.
     *
     * @param projectFolder the folder of the project; it may be a folder of an archive
     * @return the text of each file by its name, in the order of the names; empty when the project has no folder. A
     *         file that is not a text in UTF-8 has {@link PropertyModelLoader#NOT_A_TEXT} for its text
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
                if (relative.getNameCount() > 1) {
                    files.put(name, "");
                } else if (PropertyModelLoader.isRead(name)) {
                    files.put(name, text(path));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    private static String text(Path path) throws IOException {
        try {
            var text = Files.readString(path);
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            return PropertyModelLoader.NOT_A_TEXT;
        }
    }
}
