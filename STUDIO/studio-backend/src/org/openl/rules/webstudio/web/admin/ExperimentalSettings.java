package org.openl.rules.webstudio.web.admin;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.Setter;

import org.openl.config.PropertiesHolder;
import org.openl.studio.settings.converter.SettingPropertyName;

/**
 * The experimental features of OpenL Studio, which the administrator turns on. Each is off by default: it may change
 * or go away in a later release.
 *
 * @author Yury Molchan
 */
@Getter
@Setter
public class ExperimentalSettings implements SettingsHolder {

    /**
     * Whether the UI offers to create and copy tables into Markdown files. The REST API and the tables a project
     * already keeps in Markdown files do not depend on it.
     */
    public static final String MARKDOWN_TABLES = "experimental.markdown-tables";

    @Parameter(description = """
            Offer to create and copy tables into Markdown files, a table to a file, in the UI and the MCP server. \
            Markdown modules are an internal format of OpenL Tablets for its own tests and evaluations; while this \
            is off, they create tables in Excel modules only. The REST API and the tables a project keeps in \
            Markdown files do not depend on it.""")
    @SettingPropertyName(MARKDOWN_TABLES)
    private Boolean markdownTables;

    @Override
    public void load(PropertiesHolder properties) {
        markdownTables = PropertiesHolder.booleanOf(properties, MARKDOWN_TABLES);
    }

    @Override
    public void store(PropertiesHolder properties) {
        properties.setProperty(MARKDOWN_TABLES, markdownTables);
    }

    @Override
    public void revert(PropertiesHolder properties) {
        properties.revertProperties(MARKDOWN_TABLES);
        load(properties);
    }
}
