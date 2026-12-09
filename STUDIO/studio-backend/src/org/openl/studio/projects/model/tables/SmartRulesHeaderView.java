package org.openl.studio.projects.model.tables;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import lombok.Setter;
import lombok.experimental.Accessors;

/**
 * Header model for {@link SmartRulesView} table
 *
 * @author Vladyslav Pikus
 */
@JsonDeserialize(builder = SmartRulesHeaderView.Builder.class)
public final class SmartRulesHeaderView extends ARuleHeaderView {

    @JsonIgnore
    public int width;

    private SmartRulesHeaderView(Builder builder) {
        super(builder);
        this.width = builder.width;
    }

    @JsonCreator
    public static Builder builder() {
        return new Builder();
    }

    @JsonPOJOBuilder(withPrefix = "")
    @Setter
    @Accessors(fluent = true)
    public static final class Builder extends ARuleHeaderView.Builder<Builder> {
        private int width = 1;

        private Builder() {
        }

        @Override
        protected Builder self() {
            return this;
        }

        @Override
        public SmartRulesHeaderView build() {
            return new SmartRulesHeaderView(this);
        }
    }

}
