package org.openl.rules.rest.acl.model;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import org.openl.security.acl.repository.AclRepositoryType;

@Schema(implementation = String.class)
public final class AclRepositoryId {

    private static final String ID_SEPARATOR = ":";

    @Getter
    @NotNull
    private final AclRepositoryType type;

    @Getter
    private final String id;

    private AclRepositoryId(Builder builder) {
        this.type = builder.type;
        this.id = builder.id;
    }

    @JsonValue
    public String encode() {
        var src = type.name();
        if (id != null) {
            src += ID_SEPARATOR + id;
        }
        return Base64.getEncoder().encodeToString(src.getBytes(StandardCharsets.UTF_8));
    }

    @JsonCreator
    public static AclRepositoryId decode(String encoded) {
        var decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
        var separator = decoded.indexOf(ID_SEPARATOR);
        var type = separator < 0 ? decoded : decoded.substring(0, separator);
        var id = separator < 0 ? null : decoded.substring(separator + ID_SEPARATOR.length());
        if (type.isEmpty() || (id != null && (id.isEmpty() || id.contains(ID_SEPARATOR)))) {
            throw new IllegalArgumentException("Invalid id value: " + encoded);
        }
        var builder = builder()
            .type(AclRepositoryType.valueOf(type));
        if (id != null) {
            builder.id(id);
        }
        return builder.build();
    }

    public static Builder builder() {
        return new Builder();
    }

    @Setter
    @Accessors(fluent = true)
    public static final class Builder {
        private AclRepositoryType type;
        private String id;

        private Builder() {
        }

        public AclRepositoryId build() {
            return new AclRepositoryId(this);
        }
    }

}
