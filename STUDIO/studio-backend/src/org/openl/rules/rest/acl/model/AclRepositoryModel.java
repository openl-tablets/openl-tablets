package org.openl.rules.rest.acl.model;

import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonView;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

import org.openl.security.acl.permission.AclRole;
import org.openl.security.acl.repository.AclRepositoryType;

@Schema(description = "ACL Repository Model")
public final class AclRepositoryModel {

    @Getter
    @JsonView({AclView.Repository.class, AclView.Root.class})
    @Parameter(description = "Repository ID")
    private final AclRepositoryId id;

    @Getter
    @JsonView(AclView.Repository.class)
    @Parameter(description = "Repository Name")
    private final String name;

    @Getter
    @JsonView({AclView.Repository.class, AclView.Root.class})
    @Parameter(description = "Repository Type")
    private final AclRepositoryType type;

    @Getter
    @JsonView(AclView.Sid.class)
    @Parameter(description = "SID")
    private final AclSubject sid;

    @Getter
    @NotNull
    @JsonView({AclView.Repository.class, AclView.Root.class, AclView.Sid.class})
    @Parameter(description = "Role")
    private final AclRole role;

    private AclRepositoryModel(AclRepositoryId id, String name, AclRepositoryType type, AclSubject sid,
                               AclRole role) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.sid = sid;
        this.role = role;
    }

    /**
     * The role on a root of repositories, which has no name.
     */
    public static AclRepositoryModel root(AclRepositoryType type, AclRole role) {
        return new AclRepositoryModel(AclRepositoryId.builder().type(type).build(), null, type, null, role);
    }

    /**
     * The role on a repository, named by its id.
     */
    public static AclRepositoryModel repository(AclRepositoryType type, String repositoryId, AclRole role) {
        var id = AclRepositoryId.builder().type(type).id(repositoryId).build();
        return new AclRepositoryModel(id, repositoryId, type, null, role);
    }

    /**
     * The role a user or a group holds on a repository.
     */
    public static AclRepositoryModel sid(AclSubject sid, AclRole role) {
        return new AclRepositoryModel(null, null, null, sid, role);
    }
}
