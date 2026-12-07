package com.ecommerce.usermanagement.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * A customer profile.
 *
 * <p>The ID is the identity provider's subject ({@code sub} claim), so a profile always belongs to
 * exactly one login. Email addresses are stored lower-case and are unique.
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 254, unique = true)
    private String email;

    @Version
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Creates a profile.
     *
     * @param id the owner's subject ID
     * @param name display name
     * @param email normalized email address
     */
    public User(UUID id, String name, String email) {
        this.id = Objects.requireNonNull(id);
        rename(name, email);
    }

    /**
     * Changes the name and email.
     *
     * @param name display name
     * @param email normalized email address
     */
    public void rename(String name, String email) {
        this.name = Objects.requireNonNull(name);
        this.email = Objects.requireNonNull(email);
    }
}
