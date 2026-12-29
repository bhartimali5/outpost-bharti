package com.thub.outpost.challenge.repository;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.entity.OfferType;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** OP-030: the corporate_challenge table and the Challenge entity against a real Postgres. */
class ChallengePersistenceIT extends AbstractIntegrationTest {

    @Autowired
    ChallengeRepository challenges;
    @Autowired
    SectorRepository sectors;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TransactionTemplate tx;

    Sector sector;

    @BeforeEach
    void setUp() {
        cleaner.clean("corporate_challenge");
        sector = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
    }

    /** Saves in one transaction and reads back in another, so the values really come from the database. */
    private Challenge saveAndReload(Challenge challenge) {
        UUID id = challenges.saveAndFlush(challenge).getId();
        return tx.execute(status -> {
            Challenge loaded = challenges.findById(id).orElseThrow();
            loaded.getSector().getName(); // read the lazy sector while the session is open
            return loaded;
        });
    }

    // ---- save and load ---------------------------------------------------------------------------

    @Test
    void aChallengeWithoutDetail_roundTrips_withNullDetailFieldsAndHasDetailFalse() {
        Challenge loaded = saveAndReload(aChallenge(sector).byCorporate("Tata Steel").titled("Cut waste")
                .onTheme("Sustainability").withDeadline(LocalDate.of(2027, 6, 30))
                .withApplyUrl("https://tata.example/apply").withLogoUrl("https://tata.example/logo.png").build());

        assertThat(loaded.getId()).isNotNull();
        assertThat(loaded.getCorporateName()).isEqualTo("Tata Steel");
        assertThat(loaded.getTitle()).isEqualTo("Cut waste");
        assertThat(loaded.getTheme()).isEqualTo("Sustainability");
        assertThat(loaded.getDeadline()).isEqualTo(LocalDate.of(2027, 6, 30));
        assertThat(loaded.getApplyUrl()).isEqualTo("https://tata.example/apply");
        assertThat(loaded.getCorporateLogoUrl()).isEqualTo("https://tata.example/logo.png");
        assertThat(loaded.getSector().getId()).isEqualTo(sector.getId());
        assertThat(loaded.getStatus()).isEqualTo(ChallengeStatus.OPEN);
        assertThat(loaded.isPublished()).isFalse();
        assertThat(loaded.hasDetail()).isFalse();
        assertThat(loaded.getProblemStatement()).isNull();
        assertThat(loaded.getLookingFor()).isNull();
        assertThat(loaded.getEligibility()).isNull();
        assertThat(loaded.getTimeline()).isNull();
        assertThat(loaded.getOfferType()).isNull();
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
    }

    @Test
    void aChallengeWithDetail_roundTrips_withHasDetailTrue() {
        Challenge loaded = saveAndReload(aChallenge(sector).withDetail("Spoilage in the cold chain is 20%").build());

        assertThat(loaded.hasDetail()).isTrue();
        assertThat(loaded.getProblemStatement()).isEqualTo("Spoilage in the cold chain is 20%");
        assertThat(loaded.getLookingFor()).isEqualTo("A working prototype");
        assertThat(loaded.getEligibility()).isEqualTo("Registered startups");
        assertThat(loaded.getTimeline()).isEqualTo("12 weeks");
        assertThat(loaded.getOfferType()).isEqualTo(OfferType.PILOT);
    }

    @Test
    void addingAndClearingTheProblemStatement_updatesHasDetailInTheTable() {
        UUID id = challenges.saveAndFlush(aChallenge(sector).build()).getId();

        tx.executeWithoutResult(s -> challenges.findById(id).orElseThrow().setProblemStatement("Now there is one"));
        assertThat(storedHasDetail(id)).isTrue();

        tx.executeWithoutResult(s -> challenges.findById(id).orElseThrow().setProblemStatement("   "));
        assertThat(storedHasDetail(id)).isFalse();
        assertThat(jdbc.queryForObject("SELECT problem_statement FROM corporate_challenge WHERE id = ?", String.class, id))
                .isNull();
    }

    @Test
    void closedAndPublishedFlags_andEveryOfferType_roundTrip() {
        Challenge closed = saveAndReload(aChallenge(sector).closed().published().build());
        assertThat(closed.getStatus()).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(closed.isPublished()).isTrue();

        for (OfferType type : OfferType.values()) {
            Challenge c = aChallenge(sector).withDetail("A problem").build();
            c.setOfferType(type);
            assertThat(saveAndReload(c).getOfferType()).isEqualTo(type);
        }
    }

    // ---- the database refuses bad rows -----------------------------------------------------------

    @Test
    void theDatabaseRefusesAnInconsistentHasDetail() {
        UUID sectorId = sector.getId();

        // has_detail = true without a problem statement
        assertThatThrownBy(() -> insert(sectorId, "OPEN", true, null, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("has_detail_consistent");
        // a problem statement without has_detail
        assertThatThrownBy(() -> insert(sectorId, "OPEN", false, "Has text", null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("has_detail_consistent");
        // a blank statement does not count as detail
        assertThatThrownBy(() -> insert(sectorId, "OPEN", true, "   ", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        insert(sectorId, "OPEN", true, "Consistent", null); // the right combination is accepted
    }

    @Test
    void theDatabaseRefusesAnUnknownStatusOrOfferType() {
        assertThatThrownBy(() -> insert(sector.getId(), "PAUSED", false, null, null))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("status_check");
        assertThatThrownBy(() -> insert(sector.getId(), "OPEN", false, null, "GIFT"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("offer_type_check");
    }

    @Test
    void theDatabaseRefusesAMissingDeadlineApplyUrlOrAnUnknownSector() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO corporate_challenge (corporate_name, title, sector_id, theme, "
                + "apply_url) VALUES ('c', 't', ?, 'th', 'https://x.example')", sector.getId()))
                .isInstanceOf(DataIntegrityViolationException.class); // no deadline
        assertThatThrownBy(() -> jdbc.update("INSERT INTO corporate_challenge (corporate_name, title, sector_id, theme, "
                + "deadline) VALUES ('c', 't', ?, 'th', '2099-01-01')", sector.getId()))
                .isInstanceOf(DataIntegrityViolationException.class); // no apply_url
        assertThatThrownBy(() -> insert(UUID.randomUUID(), "OPEN", false, null, null))
                .isInstanceOf(DataIntegrityViolationException.class); // sector does not exist
    }

    @Test
    void aSectorInUse_cannotBeDeleted() {
        challenges.saveAndFlush(aChallenge(sector).build());

        assertThatThrownBy(() -> jdbc.update("DELETE FROM sector WHERE id = ?", sector.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- indexes ---------------------------------------------------------------------------------

    @Test
    void theIndexesFromTheStoryExist() {
        List<String> indexes = jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'corporate_challenge'", String.class);

        assertThat(indexes).contains("idx_corporate_challenge_published_status", "idx_corporate_challenge_deadline",
                "idx_corporate_challenge_sector_id");
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private boolean storedHasDetail(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT has_detail FROM corporate_challenge WHERE id = ?", Boolean.class, id));
    }

    private void insert(UUID sectorId, String status, boolean hasDetail, String problemStatement, String offerType) {
        jdbc.update("INSERT INTO corporate_challenge (corporate_name, title, sector_id, theme, deadline, status, "
                + "apply_url, has_detail, problem_statement, offer_type) "
                + "VALUES ('c', 't', ?, 'th', '2099-01-01', ?, 'https://x.example', ?, ?, ?)",
                sectorId, status, hasDetail, problemStatement, offerType);
    }
}
