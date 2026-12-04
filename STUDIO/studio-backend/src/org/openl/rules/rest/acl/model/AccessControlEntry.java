package org.openl.rules.rest.acl.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

import org.openl.security.acl.permission.AclRole;

@Schema(description = "Assigns a role to a subject for a given resource")
@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class AccessControlEntry {


    @Getter
    @Parameter(description = "Name of the role to assign")
    @NotNull
    private final AclRole role;

    @Getter
    @Parameter(description = "The subject to whom the role is assigned")
    @NotNull
    @Valid
    private final AclSubject sub;
}
