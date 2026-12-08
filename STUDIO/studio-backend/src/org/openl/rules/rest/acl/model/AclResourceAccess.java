package org.openl.rules.rest.acl.model;

import java.util.List;
import java.util.Optional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;


@Schema(description = "Access control entries for a specific resource")
@JsonDeserialize(builder = AclResourceAccess.Builder.class)
public final class AclResourceAccess {

    @Getter
    @Parameter(description = "Resource reference (e.g., repo or project)")
    @NotNull
    @Valid
    private final AclResourceRef resourceRef;

    @Getter
    @Parameter(description = "List of access control entries for this resource")
    @NotNull
    @Size(min = 1)
    @Valid
    private final List<AccessControlEntry> aces;

    private AclResourceAccess(Builder builder) {
        this.resourceRef = builder.resourceRef;
        this.aces = Optional.ofNullable(builder.aces)
                .map(List::copyOf)
                .orElse(null);
    }

    @JsonCreator
    public static Builder builder() {
        return new Builder();
    }

    @JsonPOJOBuilder(withPrefix = "")
    @Setter
    @Accessors(fluent = true)
    public static final class Builder {
        private AclResourceRef resourceRef;
        private List<AccessControlEntry> aces;

        private Builder() {
        }

        public AclResourceAccess build() {
            return new AclResourceAccess(this);
        }
    }
}
