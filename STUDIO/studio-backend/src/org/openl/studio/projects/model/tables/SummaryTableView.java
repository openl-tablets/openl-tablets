package org.openl.studio.projects.model.tables;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jspecify.annotations.Nullable;

/**
 * Summary table view model that contains summarized information about tables
 *
 * @author Vladyslav Pikus
 */
// A row of the list says nothing a whole table read says: what the compiler raised about the table, and
// whether it is written in pieces, are read for the table on screen and not for every row of a rail.
@JsonIgnoreProperties({"messages", "partial"})
public class SummaryTableView extends TableView {

    @Schema(description = "Return type of the table (e.g., Integer, String, etc.)")
    public final String returnType;

    @Schema(description = "Signature of the table")
    public final String signature;

    @Schema(description = "File where the table is located")
    public final String file;

    @Schema(description = "Excel sheet the table is written on")
    public final String sheet;

    @Schema(description = "Position of the table within the file")
    public final String pos;

    @Schema(description = """
            Values of the dimension properties that tell this version of the table from the others, inherited ones \
            included, by the technical name of the property in the order of the property definitions. A value keeps \
            its type: a date in ISO 8601, an enum by its name, several values as an array. Absent unless the table \
            has more than one version""")
    public final @Nullable Map<String, Object> dimensions;

    @Schema(description = """
            Signature the versions of one table share. Two tables carry the same value when one is \
            a version of the other. Absent unless the table has more than one version""")
    public final String overloadGroup;

    @Schema(description = """
            Set when the table is switched off by the `active` property, inherited values included. \
            An inactive table is written in the module but takes no part in the rules""")
    public final Boolean active;

    @Schema(description = """
            Category the table is filed under: the one it declares, or else the one it inherits, such \
            as from the file name of its module. Absent when it has none""")
    public final @Nullable String category;

    @Schema(description = """
            How many errors the compilation raised about this table. Absent when it raised none, so a screen \
            marking the tables that are broken has only the broken ones to read""")
    public Integer errors;

    @Schema(description = "Set when a test table exercises this one. Absent when nothing tests it")
    public Boolean hasTests;

    @Schema(description = """
            Set when a service of the project exposes the table as its API: the filters of `rules.xml` let it \
            through, and it is a rule or a Data table. Absent for any other table""")
    public Boolean exposed;

    @Schema(description = """
            Module the table is written in. Answered where the list spans more than one module — \
            a search of the project, or of everything the workspace has compiled""")
    public String module;

    @Schema(description = """
            Name of the project that module belongs to, answered only for a table of another project than the one \
            searched: a project it depends on""")
    public @Nullable String project;

    @Schema(description = """
            Identifier of that project, as the Projects API addresses it. Answered with the name of the project, \
            when the project can be addressed""")
    public @Nullable String projectId;

    protected SummaryTableView(Builder builder) {
        super(builder);
        this.returnType = builder.returnType;
        this.signature = builder.signature;
        this.file = builder.file;
        this.sheet = builder.sheet;
        this.pos = builder.pos;
        this.dimensions = builder.dimensions;
        this.overloadGroup = builder.overloadGroup;
        this.active = builder.active;
        this.category = builder.category;
    }

    /**
     * Says where the table lives: the module it is written in, and the project that module belongs to.
     *
     * <p>Told only where an answer can hold tables of more than one module, because that is where a screen
     * cannot work it out from the request it made. The project is told only for a table of a project the searched
     * one depends on.
     */
    public SummaryTableView locatedAt(String module,
                                      @Nullable String project,
                                      @Nullable String projectId) {
        this.module = module;
        this.project = project;
        this.projectId = projectId;
        return this;
    }

    /**
     * Says what the compilation made of the table: how many errors it raised, and whether anything tests it.
     *
     * <p>Neither is said where there is nothing to say — a table that compiled cleanly and a table nothing
     * tests are the ordinary case, and the screen reading the list has only what stands out to read.
     */
    public SummaryTableView reported(int errors, boolean tested) {
        this.errors = errors > 0 ? errors : null;
        this.hasTests = tested ? Boolean.TRUE : null;
        return this;
    }

    /** Says whether a service of the project exposes the table as its API. The field stays empty for any other table. */
    public SummaryTableView exposedWhen(boolean exposed) {
        this.exposed = exposed ? Boolean.TRUE : null;
        return this;
    }

    @Override
    protected int getBodyHeight() {
        throw new UnsupportedOperationException();
    }

    @Override
    protected int getBodyWidth() {
        throw new UnsupportedOperationException();
    }

    public static Builder builder() {
        return new Builder();
    }

    @NoArgsConstructor(access = AccessLevel.PRIVATE)
    @Setter
    @Accessors(fluent = true)
    public static final class Builder extends TableView.Builder<Builder> {
        private String returnType;
        private String signature;
        private String file;
        private String sheet;
        private String pos;
        private @Nullable Map<String, Object> dimensions;
        private String overloadGroup;
        private Boolean active;
        private @Nullable String category;

        @Override
        protected Builder self() {
            return this;
        }

        @Override
        public SummaryTableView build() {
            return new SummaryTableView(this);
        }
    }

}
