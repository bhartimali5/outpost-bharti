package com.thub.outpost.founder.entity;

import com.thub.outpost.common.Auditable;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * A member of Outpost: the identity every other module hangs off (spec p.1-2 "Member spine").
 *
 * <ul>
 *   <li><b>One account per founder.</b> The email is the natural key across sign-in methods: it is unique and always
 *       stored trimmed and lower-case (see {@link #normalizeEmail}), so "Asha@X.com" by email and "asha@x.com" from
 *       Google are the same person. The email cannot be changed after creation (there is no setter).</li>
 *   <li><b>Sign-in methods</b> are {@link FounderIdentity} rows, one per provider account.</li>
 *   <li><b>The password hash is nullable</b> (founders who only use Google/LinkedIn have none) and must never be
 *       copied into a DTO or a log line. Entities are never returned by the API, and DtoContractTest checks that no
 *       DTO has a hash field.</li>
 *   <li><b>The profile</b> (name, startup, stage, sector, city, website) is empty until onboarding (OP-023). The
 *       database refuses onboarded = true while a required profile field is missing.</li>
 * </ul>
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "founder")
public class Founder extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String email;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "founder_name")
    private String founderName;

    @Column(name = "startup_name")
    private String startupName;

    // Many founders share one stage. LAZY: the stage row is only loaded when someone reads it.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stage_id")
    private Stage stage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sector_id")
    private Sector sector;

    private String city;

    private String website;

    @Column(nullable = false)
    private boolean onboarded = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    // The inverse side: "mappedBy" points at FounderIdentity.founder, which owns the founder_id column.
    // cascade ALL: saving/deleting the founder saves/deletes its identities.
    // orphanRemoval: an identity removed from this set is deleted from the table (unlinking, OP-024).
    @OneToMany(mappedBy = "founder", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<FounderIdentity> identities = new HashSet<>();

    protected Founder() {
        // required by JPA
    }

    public Founder(String email, Role role) {
        this.email = normalizeEmail(email);
        this.role = role;
    }

    /**
     * The one place emails are normalized: trimmed and lower-cased. Every lookup by email must go through this too,
     * or "Asha@X.com" would not find "asha@x.com".
     *
     * Locale.ROOT, not the server's default locale: in a Turkish locale "I".toLowerCase() is a dotless "ı", which
     * would turn "INFO@X.COM" into a different address.
     */
    public static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("email must not be blank");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public void markEmailVerified() {
        this.emailVerified = true;
    }

    /** Never put this in a DTO or a log line. */
    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }

    public String getFounderName() {
        return founderName;
    }

    public void setFounderName(String founderName) {
        this.founderName = founderName;
    }

    public String getStartupName() {
        return startupName;
    }

    public void setStartupName(String startupName) {
        this.startupName = startupName;
    }

    public Stage getStage() {
        return stage;
    }

    public void setStage(Stage stage) {
        this.stage = stage;
    }

    public Sector getSector() {
        return sector;
    }

    public void setSector(Sector sector) {
        this.sector = sector;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public boolean isOnboarded() {
        return onboarded;
    }

    /** The required profile fields must be set first; the database refuses an incomplete onboarded profile. */
    public void markOnboarded() {
        this.onboarded = true;
    }

    public Role getRole() {
        return role;
    }

    /** Read-only view: add and remove identities through the methods below, so both sides stay in sync. */
    public Set<FounderIdentity> getIdentities() {
        return Collections.unmodifiableSet(identities);
    }

    /** Links a sign-in method. Sets both sides of the relationship (the identity points back at this founder). */
    public FounderIdentity addIdentity(IdentityProvider provider, String providerSubject) {
        FounderIdentity identity = new FounderIdentity(this, provider, providerSubject);
        identities.add(identity);
        return identity;
    }

    /** Unlinks a sign-in method; orphanRemoval deletes the row on the next flush. */
    public void removeIdentity(IdentityProvider provider) {
        identities.removeIf(identity -> identity.getProvider() == provider);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Founder other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Founder.class.hashCode();
    }
}
