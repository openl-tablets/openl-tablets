package org.openl.rules.security.standalone.persistence;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Setter;

/**
 * Entity representing a Personal Access Token (PAT) for user authentication.
 * Tokens are identified by base62-encoded public IDs and store secret hashes
 * of the secret portion for secure validation.
 */
@Entity
@Table(name = "OpenL_PAT_Tokens")
@Setter
public class PersonalAccessToken implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "publicId", length = 16, nullable = false, unique = true)
    private String publicId;

    @Column(name = "secretHash", nullable = false)
    private String secretHash;

    @Column(name = "createdAt", nullable = false)
    private Instant createdAt;

    @Column(name = "expiresAt")
    private Instant expiresAt;

    @Column(name = "loginName", length = 50, nullable = false)
    private String loginName;

    @Column(name = "name", length = 100, nullable = false)
    private String name;

    /**
     * Public identifier of the token (base62 encoded, 24 chars max).
     * This is the primary key and is generated in application code before persisting.
     *
     * @return token public ID
     */
    public String getPublicId() {
        return publicId;
    }

    /**
     * Secret identifier hash of the token secret.
     * Used for secure validation without storing the actual secret.
     *
     * @return hash of token secret
     */
    public String getSecretHash() {
        return secretHash;
    }

    /**
     * Timestamp when the token was created.
     *
     * @return creation timestamp
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * Timestamp when the token expires.
     * Nullable to allow tokens without expiration.
     *
     * @return expiration timestamp or null if no expiration
     */
    public Instant getExpiresAt() {
        return expiresAt;
    }

    /**
     * Login name of the user who owns this token.
     *
     * @return user's login name
     */
    public String getLoginName() {
        return loginName;
    }

    /**
     * Human-readable name/description for the token.
     * Must be unique per user (enforced by database constraint).
     *
     * @return token name
     */
    public String getName() {
        return name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PersonalAccessToken that)) {
            return false;
        }
        return Objects.equals(publicId, that.publicId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(publicId);
    }

    @Override
    public String toString() {
        return "PersonalAccessToken{publicId=" + publicId + ", name=" + name + '}';
    }
}
