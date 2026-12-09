package org.openl.rules.webstudio.web.repository.upload;

import java.util.Set;

import org.jspecify.annotations.Nullable;

import org.openl.rules.workspace.filter.PathFilter;
import org.openl.util.StringUtils;

/**
 * Ectractor for folder name paths from the top root folder.
 *
 * @author DLiauchuk
 */
public class RootFolderExtractor {
    private final Set<String> folderNames;
    private final @Nullable String rootName;
    private final PathFilter filter;

    public RootFolderExtractor(Set<String> folderNames, PathFilter filter) {
        this.folderNames = folderNames;
        this.filter = filter;
        var rootFolder = findRootFolder();
        rootName = rootFolder == null ? null : rootFolder + "/";
    }

    /**
     * Extracs the folder from the root folder(if exists).
     *
     * @param folderName folder name to be extracted from the root folder.
     * @return extracted folder name from the root folder.<br>
     * E.g. folderName: <code>org/package/sources/</code>. if the root folder is <code>org</code>, the result
     * will be <code>package/sources/</code>.
     */
    public String extractFromRootFolder(String folderName) {
        String result = null;
        if (rootName != null) {
            if (folderName != null && folderName.startsWith(rootName) && !folderName.equals(rootName)) {
                result = folderName.substring(rootName.length());
            }
            return result;
        }
        return folderName;
    }

    /**
     * Finds the single folder every name lies in. A folder the filter leaves out, such as the {@code __MACOSX} folder
     * of an archive made by macOS, is not taken into account.
     *
     * @return the name of the root folder, or {@code null} when a name lies outside it or there are several
     */
    private @Nullable String findRootFolder() {
        String rootFolder = null;

        for (String name : folderNames) {
            if (!name.contains("/")) {
                return null;
            }
            if (isValidFolderName(name)) {
                var folder = getFolderName(name);
                rootFolder = StringUtils.isNotEmpty(rootFolder) ? rootFolder : folder;

                if (!folder.equals(rootFolder)) {
                    return null;
                }
            }
        }

        return StringUtils.isNotEmpty(rootFolder) ? rootFolder : null;
    }

    private boolean isValidFolderName(String name) {
        return filter == null || filter.accept(getFolderName(name));
    }

    private String getFolderName(String path) {
        var ind = path.indexOf('/');
        if (ind > -1) {
            return path.substring(0, ind);
        }

        return "";
    }

}
