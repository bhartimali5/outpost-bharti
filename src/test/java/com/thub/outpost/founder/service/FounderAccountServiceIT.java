package com.thub.outpost.founder.service;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * OP-016's required test: a unique-email violation surfaces as ConflictException, against a real Postgres.
 *
 * NOT @Transactional on purpose: each create() commits (or rolls back) for real, as in production. That is the
 * only way to prove a failed create leaves nothing behind. Tables are emptied before each test instead.
 */
class FounderAccountServiceIT extends AbstractIntegrationTest {

    @Autowired
    FounderAccountService service;
    @Autowired
    FounderRepository founders;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestDataCleaner cleaner;

    @BeforeEach
    void cleanTables() {
        cleaner.clean("founder");
    }

    @Test
    void create_savesTheFounderAndTheirIdentities() {
        Founder created = service.create(aFounder().withEmail("asha@example.com")
                .withIdentity(IdentityProvider.EMAIL, "asha@example.com").build());

        assertThat(created.getId()).isNotNull();
        assertThat(founders.findByEmail("asha@example.com")).isPresent();
        assertThat(rows("founder_identity")).isEqualTo(1);
    }

    @Test
    void aDuplicateEmail_isAConflict_EMAIL_TAKEN() {
        service.create(aFounder().withEmail("asha@example.com").build());

        assertThatThrownBy(() -> service.create(aFounder().withEmail("asha@example.com").build()))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getCode()).isEqualTo("EMAIL_TAKEN");
                });
        assertThat(founders.count()).isEqualTo(1);
    }

    @Test
    void theSameEmailInDifferentCaseOrWithSpaces_isStillAConflict() {
        service.create(aFounder().withEmail("asha@example.com").build());

        assertThatThrownBy(() -> service.create(aFounder().withEmail("  ASHA@Example.com ").build()))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("EMAIL_TAKEN"));
    }

    @Test
    void theSameProviderAccountOnTwoFounders_isAConflict_andTheSecondFounderIsNotSaved() {
        service.create(aFounder().withIdentity(IdentityProvider.GOOGLE, "google-sub-1").build());

        assertThatThrownBy(() -> service.create(aFounder().withIdentity(IdentityProvider.GOOGLE, "google-sub-1").build()))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("IDENTITY_ALREADY_LINKED"));
        // The second founder's row was inserted before its identity failed; the rollback removed it again.
        assertThat(founders.count()).isEqualTo(1);
        assertThat(rows("founder_identity")).isEqualTo(1);
    }

    @Test
    void otherIntegrityErrors_areNotDisguisedAsConflicts() {
        Founder incomplete = aFounder().build();
        incomplete.markOnboarded(); // onboarded without a profile: a programming error, not a client conflict

        assertThatThrownBy(() -> service.create(incomplete))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("founder_onboarded_profile_complete");
        assertThat(founders.count()).isZero();
    }

    private int rows(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
