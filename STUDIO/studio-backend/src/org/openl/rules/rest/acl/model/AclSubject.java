package org.openl.rules.rest.acl.model;

import java.util.Comparator;
import jakarta.validation.constraints.NotEmpty;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Sid;

@lombok.Builder(builderClassName = "Builder")
@Jacksonized
public class AclSubject {

    public static final Comparator<AclSubject> COMPARATOR = Comparator.comparing(AclSubject::getSid);

    @Getter
    @Parameter(description = "SID name")
    @NotEmpty
    private final String sid;

    @Getter
    @Parameter(description = "Is principal")
    private final Boolean principal;

    public static AclSubject of(Sid sid) {
        var builder = builder();
        switch (sid) {
            case PrincipalSid user -> builder.principal(true).sid(user.getPrincipal());
            case GrantedAuthoritySid group -> builder.sid(group.getGrantedAuthority());
            default -> throw new IllegalArgumentException("Unsupported Sid type: " + sid.getClass());
        }
        return builder.build();
    }

    public Sid toSid() {
        if (Boolean.TRUE.equals(principal)) {
            return new PrincipalSid(sid);
        } else {
            return new GrantedAuthoritySid(sid);
        }
    }
}
