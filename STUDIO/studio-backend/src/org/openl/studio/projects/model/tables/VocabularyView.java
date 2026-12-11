package org.openl.studio.projects.model.tables;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Setter;
import lombok.experimental.Accessors;

import org.openl.util.CollectionUtils;

/**
 * {@code Vocabulary} table model
 *
 * @author Vladyslav Pikus
 */
@JsonDeserialize(builder = VocabularyView.Builder.class)
public final class VocabularyView extends TableView implements EditableTableView {

    private static final int BASE_BODY_WIDTH = 1;

    public static final String TABLE_TYPE = "Vocabulary";

    @Schema(description = "Type of vocabulary values (e.g., String, Integer, etc.)")
    public final String type;

    @Schema(description = "Collection of vocabulary values")
    public final Collection<VocabularyValueView> values;

    private VocabularyView(Builder builder) {
        super(builder);
        this.type = builder.type;
        // Left out of the JSON when there are none, as it is read for a table without them
        this.values = Objects.requireNonNullElse(builder.values, List.of());
    }

    @Override
    protected int getBodyHeight() {
        return CollectionUtils.isNotEmpty(values) ? values.size() : 0;
    }

    @Override
    protected int getBodyWidth() {
        return BASE_BODY_WIDTH;
    }

    @JsonCreator
    public static Builder builder() {
        return new Builder();
    }

    @Override
    public String getTableType() {
        return tableType;
    }

    @JsonPOJOBuilder(withPrefix = "")
    @Setter
    @Accessors(fluent = true)
    public static final class Builder extends TableView.Builder<Builder> {
        private String type;
        private Collection<VocabularyValueView> values;

        private Builder() {
            tableType(TABLE_TYPE);
        }

        @Override
        protected Builder self() {
            return this;
        }

        @Override
        public VocabularyView build() {
            return new VocabularyView(this);
        }
    }

}
