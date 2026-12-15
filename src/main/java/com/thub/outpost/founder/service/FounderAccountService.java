package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.repository.FounderRepository;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates founder accounts. Sign-up (OP-017) and Google/LinkedIn login (OP-020) will both create founders through
 * this one method, so the "one account per email" rule is enforced in one place.
 *
 * <b>Why the database decides, not a check first.</b> Checking "does this email exist?" and then inserting has a
 * gap: two sign-ups with the same email can both pass the check. The unique constraint cannot be raced, so we just
 * insert and translate the constraint's error into a clean 409 for the client.
 *
 * <b>Why only some errors are translated.</b> Only violations of the unique constraints listed below are the
 * caller's conflict. Any other integrity error (a broken CHECK, a missing stage) means our code built a bad row:
 * that is a bug, and it stays a DataIntegrityViolationException, which the API reports as a 500.
 */
@Service
@Transactional
public class FounderAccountService {

    /** Unique-constraint name (from V3__create_founder_tables.sql) to the conflict the client receives. */
    private static final Map<String, Conflict> CONFLICTS = Map.of(
            "founder_email_unique",
            new Conflict("EMAIL_TAKEN", "An account with this email already exists"),
            "founder_identity_provider_subject_unique",
            new Conflict("IDENTITY_ALREADY_LINKED", "This sign-in account is already linked to another founder"));

    private final FounderRepository founders;

    public FounderAccountService(FounderRepository founders) {
        this.founders = founders;
    }

    /**
     * Saves a new founder together with its identities.
     *
     * @throws ConflictException (409) EMAIL_TAKEN or IDENTITY_ALREADY_LINKED
     */
    public Founder create(Founder founder) {
        try {
            // saveAndFlush, not save: the INSERT must run HERE, inside the try. With save, Hibernate would delay
            // the INSERT until the transaction commits, after this method has returned, and the constraint error
            // would escape untranslated.
            return founders.saveAndFlush(founder);
        } catch (DataIntegrityViolationException e) {
            Conflict conflict = violatedConstraint(e).map(CONFLICTS::get).orElse(null);
            if (conflict == null) {
                throw e; // not something the client can fix: let it surface as a 500
            }
            throw new ConflictException(conflict.code(), conflict.message());
        }
    }

    /**
     * Spring wraps Hibernate's ConstraintViolationException, which knows the constraint's name (Hibernate reads it
     * from the PostgreSQL error message). Walk the cause chain to find it.
     */
    private static Optional<String> violatedConstraint(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && violation.getConstraintName() != null) {
                return Optional.of(violation.getConstraintName().toLowerCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }

    private record Conflict(String code, String message) {
    }
}
