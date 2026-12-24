package org.openl.rules.project.model;

import static org.openl.rules.project.model.WebstudioConfiguration.WEBSTUDIO_CONFIGURATION;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlTransient;
import jakarta.xml.bind.annotation.adapters.XmlAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;

import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.util.FileTypeHelper;
import org.openl.util.FileUtils;
import org.openl.util.StringUtils;
import org.openl.util.formatters.FileNameFormatter;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlRootElement(name = "module")
@Getter
@Setter
public class Module {
    /** The leading steps into the current folder, such as {@code ./}, {@code ././} or {@code .//}. */
    private static final Pattern CURRENT_FOLDER = Pattern.compile("^(?:\\./++)++");

    @XmlJavaTypeAdapter(CollapsedStringAdapter2.class)
    private String name;
    @XmlElement(name = "rules-root")
    @XmlJavaTypeAdapter(RulesRootPathAdapter.class)
    private String rulesRootPath;
    @XmlTransient
    private ProjectDescriptor project;
    @XmlTransient
    private Map<String, Object> properties;
    @XmlElement(name = WEBSTUDIO_CONFIGURATION)
    @XmlJavaTypeAdapter(WebstudioConfiguration.Adapter.class)
    private WebstudioConfiguration webstudioConfiguration = new WebstudioConfiguration();
    @XmlTransient
    private String wildcardRulesRootPath;
    @XmlElement(name = "method-filter")
    private MethodFilter methodFilter;

    /**
     * Sets the path of the module, or the pattern of the paths of its modules.
     *
     * <p>A leading {@code ./} is left out, so {@code ./rules/Main.xlsx} is the same path as {@code rules/Main.xlsx}
     * and {@code ./rules/*.xlsx} the same pattern as {@code rules/*.xlsx}. It is left out with every slash that
     * repeats it, as in {@code .//rules/Main.xlsx}. A path of the project folder alone is {@code ./}.
     */
    public void setRulesRootPath(@Nullable String rulesRootPath) {
        this.rulesRootPath = withoutCurrentFolder(rulesRootPath);
    }

    private static @Nullable String withoutCurrentFolder(@Nullable String path) {
        if (path == null) {
            return null;
        }
        var rest = CURRENT_FOLDER.matcher(path).replaceFirst("");
        return rest.isEmpty() && !path.isEmpty() ? "./" : rest;
    }

    @SuppressWarnings("unused")
    private void beforeMarshal(Marshaller marshaller) {
        name = StringUtils.trimToNull(name);
        rulesRootPath = StringUtils.trimToNull(rulesRootPath);
        if (MethodFilter.isEmpty(methodFilter)) {
            methodFilter = null;
        }
    }

    /**
     * The name this module is known by.
     *
     * <p>A module that declares no name of its own is known by the base name of its path. When the engine reads the
     * project, it adds the folders of the path to that name if another module has it too, as
     * {@link ModuleNames#nameApart} tells.
     *
     * <p>A pattern names no single file, so a pattern that declares no name has none: the modules it stands for
     * are named after the files it matched, not after the pattern.
     */
    public @Nullable String getResolvedName() {
        if (StringUtils.isNotBlank(name)) {
            return name;
        }
        if (rulesRootPath == null || isModuleWithWildcard()) {
            return null;
        }
        // A file is named without its extension, a module folder by its whole name: a dot in it is no extension
        if (FileTypeHelper.isExcelFile(rulesRootPath) || FileTypeHelper.isMarkdownFile(rulesRootPath)) {
            return FileUtils.getBaseName(rulesRootPath);
        }
        return FileUtils.getName(rulesRootPath.endsWith("/")
                ? rulesRootPath.substring(0, rulesRootPath.length() - 1)
                : rulesRootPath);
    }

    public Path getRulesPath() {
        return project.getProjectFolder().resolve(rulesRootPath).toAbsolutePath();
    }

    public String getRelativeUri() {
        return Optional.ofNullable(project.getProjectFolder().getParent())
                .orElse(project.getProjectFolder())
                .toUri()
                .relativize(getRulesPath().toUri())
                .toString();
    }

    /**
     * Whether a table is one of this module.
     *
     * <p>The URI of a table names the file of its module, then the place of the table in the file after {@code ?}.
     * A module owns the tables of its own file only: a module of {@code Main.xls} owns no table of
     * {@code Main.xlsx}. A module written as a folder owns the tables of every Markdown file in it; a workbook in the
     * folder is a module of its own.
     *
     * @param tableUri the URI of the table, or {@code null}
     * @return {@code true} if the table is in the file of this module
     */
    public boolean containsTable(@Nullable String tableUri) {
        if (tableUri == null || getRulesRootPath() == null) {
            // Eclipse project
            return false;
        }
        return ownsTable(getRelativeUri(), tableUri);
    }

    /**
     * Whether a module at the given address owns a table, as {@link #containsTable} tells: the tables of its own file,
     * or those of the Markdown files under its folder.
     *
     * @param moduleUri the address of the module, see {@link #getRelativeUri}; one of a folder ends with {@code /}
     * @param tableUri  the address of the table, or of the file it is in
     */
    public static boolean ownsTable(String moduleUri, String tableUri) {
        if (!tableUri.startsWith(moduleUri)) {
            return false;
        }
        if (moduleUri.endsWith("/")) {
            return FileTypeHelper.isMarkdownFile(XlsUrlParser.fileUriOf(tableUri));
        }
        return tableUri.length() == moduleUri.length() || tableUri.charAt(moduleUri.length()) == '?';
    }

    @Override
    public String toString() {
        return name;
    }

    public boolean isModuleWithWildcard() {
        return rulesRootPath != null && (rulesRootPath.contains("*") || rulesRootPath.contains("?"));
    }

    @XmlAccessorType(XmlAccessType.FIELD)
    static class RulesRootPathXml {
        @XmlAttribute
        String path;
    }

    /**
     * Reads the path as written, with a backslash read as {@code /} and without a leading {@code ./}: one spelling
     * for every consumer.
     */
    static class RulesRootPathAdapter extends XmlAdapter<RulesRootPathXml, String> {
        @Override
        public String unmarshal(RulesRootPathXml v) {
            var path = v == null ? null : StringUtils.trimToNull(v.path);
            return path == null ? null : withoutCurrentFolder(FileNameFormatter.normalizePath(path));
        }

        @Override
        public RulesRootPathXml marshal(String v) {
            if (v == null) {
                return null;
            }
            var xml = new RulesRootPathXml();
            xml.path = v;
            return xml;
        }
    }

}
