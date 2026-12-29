package com.thub.outpost.founder.service;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates T-Hub's admin account at startup when it does not exist yet (OP-027).
 *
 * <b>Why a startup runner and not a Flyway migration.</b> A migration runs once and is committed to git, so it would
 * need either the password hash in git (anyone with the repo can attack it offline) or the plaintext in the migration
 * (worse). A runner reads ADMIN_EMAIL and ADMIN_PASSWORD from the environment of each deployment and hashes the
 * password at runtime, so no secret is ever in the repository, and each environment has its own admin.
 *
 * <b>Rules</b>
 * <ul>
 *   <li>Idempotent: if the email already has an account, nothing changes. In particular the password is NOT reset on
 *       restart, so changing ADMIN_PASSWORD later does nothing (use "forgot password" to change it).</li>
 *   <li>It never promotes an existing FOUNDER account to ADMIN: that would let anyone who signed up with the
 *       configured email first become admin. It logs a warning instead.</li>
 *   <li>The account is created verified (there is no inbox flow for it) and not onboarded: admins skip onboarding.</li>
 *   <li>A password that sign-up would refuse (under 10 or over 72 bytes) stops startup: a misconfigured admin should
 *       fail loudly at deploy time, not silently leave the system without one.</li>
 * </ul>
 */
@Component
public class AdminAccountSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountSeeder.class);
    static final int MIN_PASSWORD_LENGTH = 10;

    private final AdminProperties properties;
    private final FounderRepository founders;
    private final FounderAccountService accounts;
    private final PasswordEncoder passwordEncoder;

    public AdminAccountSeeder(AdminProperties properties, FounderRepository founders, FounderAccountService accounts,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.founders = founders;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed();
    }

    /** Creates the admin when configured and missing. Public so tests can call it directly. */
    public void seed() {
        if (!properties.isConfigured()) {
            log.info("No admin account configured (ADMIN_EMAIL / ADMIN_PASSWORD): skipping");
            return;
        }
        String email = Founder.normalizeEmail(properties.email());
        Optional<Founder> existing = founders.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != Role.ADMIN) {
                log.warn("ADMIN_EMAIL {} belongs to a non-admin account: not promoting it. Use another email", email);
            }
            return;
        }
        requireUsablePassword(properties.password());
        Founder admin = new Founder(email, Role.ADMIN);
        admin.markEmailVerified();
        admin.setPasswordHash(passwordEncoder.encode(properties.password()));
        admin.addIdentity(IdentityProvider.EMAIL, admin.getEmail());
        accounts.create(admin);
        log.info("Created the admin account {}", email);
    }

    private static void requireUsablePassword(String password) {
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > PasswordPolicy.MAX_BYTES) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at most " + PasswordPolicy.MAX_BYTES + " bytes");
        }
    }
}
