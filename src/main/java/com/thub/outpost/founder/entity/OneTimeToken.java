package com.thub.outpost.founder.entity;

import com.thub.outpost.common.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.Hibernate;

/**
 * The shared shape of single-use, emailed tokens: email verification (OP-018) and password reset (OP-019).
 * Only the SHA-256 hash of the token is stored. A token is usable while it is unused and unexpired.
 *
 * {@code @MappedSuperclass}: not a table itself. Each subclass is its own entity with its own table and the same
 * columns, so the code is written once while the two kinds of token can never be mixed up (see
 * PasswordResetToken for why they are separate tables).
 */
@MappedSuperclass
public abstract class OneTimeToken extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "founder_id", nullable = false)
    private Founder founder;

    @Column(name = "token_hash", nullable = false)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    protected OneTimeToken() {
        // required by JPA
    }

    protected OneTimeToken(Founder founder, String tokenHash, Instant expiresAt) {
        this.founder = founder;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    public UUID getId() {
        return id;
    }

    public Founder getFounder() {
        return founder;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    /** The expiry moment itself counts as expired. */
    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }

    /** Equal when same entity class and same id. Hibernate.getClass sees through lazy-loading proxies. */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof OneTimeToken other
                && Hibernate.getClass(this) == Hibernate.getClass(other)
                && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
