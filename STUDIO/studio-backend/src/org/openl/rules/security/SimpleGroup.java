package org.openl.rules.security;

import java.io.Serial;
import java.util.Collection;
import java.util.List;

import lombok.Getter;
import lombok.Setter;
import org.springframework.security.core.GrantedAuthority;

public class SimpleGroup implements Group {

    @Serial
    private static final long serialVersionUID = 1L;

    @Setter
    private String name;
    @Getter
    private Collection<GrantedAuthority> privileges;

    /** Constructs a group that holds no privilege, to be named afterwards. */
    public SimpleGroup() {
        this.privileges = List.of();
    }

    /**
     * Construct new group
     *
     * @param privileges nested authorities (privileges and groups)
     */
    public SimpleGroup(String name, Collection<GrantedAuthority> privileges) {
        this.name = name;
        this.privileges = privileges;
    }

    @Override
    public String getAuthority() {
        return name;
    }

    @Override
    public String toString() {
        return name;
    }
}
