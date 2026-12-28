package com.thub.outpost.support;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Test Data Builder for {@link Founder}.
 *
 * <pre>
 * Founder f = FounderBuilder.aFounder().withEmail("asha@example.com").verified().onboarded(stage, sector).build();
 * </pre>
 *
 * The default email is random, so two founders built in one test never clash on the unique email by accident.
 * build() returns an unsaved entity.
 */
public final class FounderBuilder {

    private String email = "founder-" + UUID.randomUUID() + "@example.com";
    private Role role = Role.FOUNDER;
    private boolean emailVerified;
    private String passwordHash;
    private boolean onboarded;
    private Stage stage;
    private Sector sector;
    private String website;
    private final Map<IdentityProvider, String> identities = new LinkedHashMap<>();

    private FounderBuilder() {
    }

    public static FounderBuilder aFounder() {
        return new FounderBuilder();
    }

    public FounderBuilder withEmail(String email) {
        this.email = email;
        return this;
    }

    public FounderBuilder admin() {
        this.role = Role.ADMIN;
        return this;
    }

    public FounderBuilder verified() {
        this.emailVerified = true;
        return this;
    }

    public FounderBuilder withPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
        return this;
    }

    /** A complete profile (fixed name, startup and city) plus the given stage and sector, and onboarded = true. */
    public FounderBuilder onboarded(Stage stage, Sector sector) {
        this.onboarded = true;
        this.stage = stage;
        this.sector = sector;
        return this;
    }

    public FounderBuilder withWebsite(String website) {
        this.website = website;
        return this;
    }

    public FounderBuilder withIdentity(IdentityProvider provider, String subject) {
        identities.put(provider, subject);
        return this;
    }

    public Founder build() {
        Founder founder = new Founder(email, role);
        if (emailVerified) {
            founder.markEmailVerified();
        }
        founder.setPasswordHash(passwordHash);
        founder.setWebsite(website);
        if (onboarded) {
            founder.setFounderName("Asha Rao");
            founder.setStartupName("Acme Labs");
            founder.setStage(stage);
            founder.setSector(sector);
            founder.setCity("Hyderabad");
            founder.markOnboarded();
        }
        identities.forEach(founder::addIdentity);
        return founder;
    }
}
