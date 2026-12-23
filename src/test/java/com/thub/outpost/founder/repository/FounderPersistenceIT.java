package com.thub.outpost.founder.repository;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.FounderIdentity;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The founder tables and their mapping, against a real Postgres.
 *
 * @Transactional: each test is rolled back at the end, and lazy stage/sector can be read on reload.
 * Each raw-SQL test that expects a database error has only ONE failing statement: after an error, PostgreSQL
 * refuses every further statement in the same transaction.
 */
@Transactional
class FounderPersistenceIT extends AbstractIntegrationTest {

    @Autowired
    FounderRepository founders;
    @Autowired
    StageRepository stages;
    @Autowired
    SectorRepository sectors;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestDataCleaner cleaner;

    Stage stage;
    Sector sector;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder"); // CASCADE also empties founder_identity
        stage = stages.findAll().get(0);
        sector = sectors.findAll().get(0);
    }

    // ---- mapping ---------------------------------------------------------------------------------

    @Test
    void saveAndReload_keepsEveryField() {
        Founder saved = founders.save(aFounder().withEmail("asha@example.com").verified()
                .withPasswordHash("$2a$10$fakehashfakehashfakehashfakehashfakehashfakehashfake")
                .onboarded(stage, sector).withWebsite("https://acme.example").build());
        flushAndClear();

        Founder reloaded = founders.findById(saved.getId()).orElseThrow();

        assertThat(reloaded).isNotSameAs(saved);
        assertThat(reloaded.getEmail()).isEqualTo("asha@example.com");
        assertThat(reloaded.isEmailVerified()).isTrue();
        assertThat(reloaded.hasPassword()).isTrue();
        assertThat(reloaded.getFounderName()).isEqualTo("Asha Rao");
        assertThat(reloaded.getStartupName()).isEqualTo("Acme Labs");
        assertThat(reloaded.getStage()).isEqualTo(stage);
        assertThat(reloaded.getStage().getName()).isEqualTo(stage.getName()); // lazy, loaded on access
        assertThat(reloaded.getSector()).isEqualTo(sector);
        assertThat(reloaded.getCity()).isEqualTo("Hyderabad");
        assertThat(reloaded.getWebsite()).isEqualTo("https://acme.example");
        assertThat(reloaded.isOnboarded()).isTrue();
        assertThat(reloaded.getRole()).isEqualTo(Role.FOUNDER);
    }

    @Test
    void aNewFounder_needsOnlyAnEmail_andGetsSafeDefaults() {
        Founder saved = founders.save(aFounder().build());
        flushAndClear();

        Founder reloaded = founders.findById(saved.getId()).orElseThrow();

        assertThat(reloaded.isEmailVerified()).isFalse();
        assertThat(reloaded.hasPassword()).isFalse(); // OAuth-only founders have no password
        assertThat(reloaded.isOnboarded()).isFalse();
        assertThat(reloaded.getFounderName()).isNull();
        assertThat(reloaded.getStage()).isNull();
        assertThat(reloaded.getCreatedAt()).isNotNull();
        assertThat(reloaded.getUpdatedAt()).isNotNull();
    }

    @Test
    void email_isStoredTrimmedAndLowerCase_andFoundByItsNormalizedForm() {
        founders.save(aFounder().withEmail("  Asha.Rao@Example.COM ").build());
        flushAndClear();

        assertThat(jdbc.queryForObject("SELECT email FROM founder", String.class)).isEqualTo("asha.rao@example.com");
        assertThat(founders.findByEmail(Founder.normalizeEmail("ASHA.RAO@example.com"))).isPresent();
        assertThat(founders.findByEmail("nobody@example.com")).isEmpty();
    }

    @Test
    void enums_areStoredAsText() {
        Founder saved = founders.save(aFounder().admin().withIdentity(IdentityProvider.GOOGLE, "google-sub").build());
        flushAndClear();

        assertThat(jdbc.queryForObject("SELECT role FROM founder WHERE id = ?", String.class, saved.getId()))
                .isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("SELECT provider FROM founder_identity WHERE founder_id = ?", String.class,
                saved.getId())).isEqualTo("GOOGLE");
    }

    // ---- identities ------------------------------------------------------------------------------

    @Test
    void identities_areSavedWithTheirFounder_andHaveALinkedAt() {
        Founder saved = founders.save(aFounder()
                .withIdentity(IdentityProvider.EMAIL, "asha@example.com")
                .withIdentity(IdentityProvider.GOOGLE, "google-sub-1").build());
        flushAndClear();

        Founder reloaded = founders.findById(saved.getId()).orElseThrow();

        assertThat(reloaded.getIdentities()).extracting(FounderIdentity::getProvider)
                .containsExactlyInAnyOrder(IdentityProvider.EMAIL, IdentityProvider.GOOGLE);
        assertThat(reloaded.getIdentities()).allSatisfy(identity -> {
            assertThat(identity.getFounder()).isEqualTo(reloaded);
            assertThat(identity.getLinkedAt()).isNotNull();
        });
    }

    @Test
    void removingAnIdentity_deletesItsRow() {
        Founder founder = founders.save(aFounder()
                .withIdentity(IdentityProvider.EMAIL, "x@example.com")
                .withIdentity(IdentityProvider.GOOGLE, "google-sub").build());
        entityManager.flush();

        founder.removeIdentity(IdentityProvider.GOOGLE);
        entityManager.flush();

        assertThat(identityRowsOf(founder.getId())).isEqualTo(1);
    }

    @Test
    void deletingAFounder_deletesTheirIdentities() {
        Founder founder = founders.save(aFounder().withIdentity(IdentityProvider.GOOGLE, "google-sub").build());
        entityManager.flush();

        founders.delete(founder);
        entityManager.flush();

        assertThat(identityRowsOf(founder.getId())).isZero();
    }

    // ---- what the database itself refuses (raw SQL, bypassing the entity) ------------------------

    @Test
    void database_rejectsAnEmailThatIsNotLowerCase() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO founder (email) VALUES ('Asha@Example.com')"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("founder_email_lower_case");
    }

    @Test
    void database_rejectsADuplicateEmail() {
        jdbc.update("INSERT INTO founder (email) VALUES ('asha@example.com')");

        assertThatThrownBy(() -> jdbc.update("INSERT INTO founder (email) VALUES ('asha@example.com')"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("founder_email_unique");
    }

    @Test
    void database_rejectsAnUnknownRole() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO founder (email, role) VALUES ('a@example.com', 'OWNER')"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("founder_role_check");
    }

    @Test
    void database_rejectsAnUnknownProvider() {
        UUID founderId = founders.save(aFounder().build()).getId();
        entityManager.flush();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO founder_identity (founder_id, provider, provider_subject) VALUES (?, 'FACEBOOK', 'x')",
                founderId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("founder_identity_provider_check");
    }

    @Test
    void database_rejectsAnOnboardedFounderWithAnIncompleteProfile() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO founder (email, onboarded, founder_name) VALUES ('a@example.com', true, 'Asha')"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("founder_onboarded_profile_complete");
    }

    @Test
    void database_rejectsASecondIdentityOfTheSameProviderForOneFounder() {
        UUID founderId = founders.save(aFounder().withIdentity(IdentityProvider.GOOGLE, "sub-1").build()).getId();
        entityManager.flush();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO founder_identity (founder_id, provider, provider_subject) VALUES (?, 'GOOGLE', 'sub-2')",
                founderId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("founder_identity_founder_provider_unique");
    }

    @Test
    void aStageUsedByAFounder_cannotBeDeleted() {
        founders.save(aFounder().onboarded(stage, sector).build());
        entityManager.flush();

        assertThatThrownBy(() -> jdbc.update("DELETE FROM stage WHERE id = ?", stage.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private int identityRowsOf(UUID founderId) {
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT count(*) AS n FROM founder_identity WHERE founder_id = ?", founderId);
        return ((Number) row.get("n")).intValue();
    }
}
