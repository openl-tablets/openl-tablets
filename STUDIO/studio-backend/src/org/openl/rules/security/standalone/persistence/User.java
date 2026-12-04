package org.openl.rules.security.standalone.persistence;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import lombok.Setter;

import org.openl.rules.security.UserExternalFlags;

/**
 * This class contains information about application user.
 *
 * @author Andrey Naumenko
 */
@Entity
@Table(name = "OpenL_Users") // "USER" is a reserved word in SQL92/SQL99
@Setter
public class User implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    /** The longest first name and last name the table keeps. */
    public static final int NAME_LENGTH = 50;
    /** The longest e-mail address the table keeps. */
    public static final int EMAIL_LENGTH = 254;
    /** The longest display name the table keeps. */
    public static final int DISPLAY_NAME_LENGTH = 64;
    private String loginName;
    private String passwordHash;
    private String firstName;
    private String surname;
    private String email;
    private String displayName;
    private int flags;
    private Instant lastLoginTime;

    /**
     * First name.
     */
    @Column(name = "firstName", length = NAME_LENGTH)
    public String getFirstName() {
        return firstName;
    }

    /**
     * Login name of user.
     */
    @Id
    @Column(name = "loginName", length = 50, nullable = false, unique = true)
    @UsernameConstraints
    public String getLoginName() {
        return loginName;
    }

    /**
     * Password of user.
     */
    @Column(name = "password", length = 128, nullable = true)
    public String getPasswordHash() {
        return passwordHash;
    }

    /**
     * Surname.
     */
    @Column(name = "surname", length = NAME_LENGTH)
    public String getSurname() {
        return surname;
    }

    @Column(name = "email", length = EMAIL_LENGTH)
    public String getEmail() {
        return email;
    }

    @Column(name = "displayName", length = DISPLAY_NAME_LENGTH)
    public String getDisplayName() {
        return displayName;
    }

    @Column(name = "flags")
    public int getFlags() {
        return flags;
    }

    /**
     * Time of the last successful sign-in. {@code null} when the user has never signed in.
     */
    @Column(name = "lastLogin")
    public Instant getLastLoginTime() {
        return lastLoginTime;
    }

    @Transient
    public UserExternalFlags getUserExternalFlags() {
        return UserExternalFlags.builder(flags).build();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (!(o instanceof User user))
            return false;

        return Objects.equals(loginName, user.loginName);
    }

    @Override
    public int hashCode() {
        return loginName != null ? loginName.hashCode() : 0;
    }

    @Override
    public String toString() {
        return "User{loginName=" + loginName + '}';
    }
}
