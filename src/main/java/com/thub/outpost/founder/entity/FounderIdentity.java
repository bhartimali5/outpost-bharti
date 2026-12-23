package com.thub.outpost.founder.entity;

import com.thub.outpost.common.Auditable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One way a founder signs in: a provider (GOOGLE, LINKEDIN, EMAIL) plus that provider's stable id for the person.
 *
 * It is owned by its {@link Founder}: create it with {@link Founder#addIdentity}, never on its own, so the two
 * sides of the relationship always agree. Saving or deleting the founder saves or deletes its identities.
 */
@Entity
@Table(name = "founder_identity")
public class FounderIdentity extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // The owning side of the relationship: this column (founder_id) is what links the two tables.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "founder_id", nullable = false)
    private Founder founder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IdentityProvider provider;

    @Column(name = "provider_subject", nullable = false)
    private String providerSubject;

    protected FounderIdentity() {
        // required by JPA
    }

    /** Package-private: only Founder.addIdentity creates identities. */
    FounderIdentity(Founder founder, IdentityProvider provider, String providerSubject) {
        this.founder = founder;
        this.provider = provider;
        this.providerSubject = providerSubject;
    }

    public UUID getId() {
        return id;
    }

    public Founder getFounder() {
        return founder;
    }

    public IdentityProvider getProvider() {
        return provider;
    }

    public String getProviderSubject() {
        return providerSubject;
    }

    /** When this sign-in method was linked: the row's creation time. */
    public Instant getLinkedAt() {
        return getCreatedAt();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof FounderIdentity other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return FounderIdentity.class.hashCode();
    }
}
