package com.thub.outpost.mentor.repository;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorLink;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** OP-036: the mentor tables and entities against a real Postgres. */
class MentorPersistenceIT extends AbstractIntegrationTest {

    @Autowired
    MentorRepository mentors;
    @Autowired
    ExpertiseTagRepository tags;
    @Autowired
    StageRepository stages;
    @Autowired
    SectorRepository sectors;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TransactionTemplate tx;

    ExpertiseTag fundraising;
    ExpertiseTag gtm;
    ExpertiseTag hiring;

    @BeforeEach
    void setUp() {
        cleaner.clean("mentor", "expertise_tag");
        fundraising = tags.save(new ExpertiseTag("Fundraising"));
        gtm = tags.save(new ExpertiseTag("Go-to-market"));
        hiring = tags.save(new ExpertiseTag("Hiring"));
    }

    /** Saves in one transaction and reads back in another, so the values really come from the database. */
    private Mentor saveAndReload(Mentor mentor) {
        UUID id = mentors.saveAndFlush(mentor).getId();
        return tx.execute(status -> {
            Mentor loaded = mentors.findById(id).orElseThrow();
            loaded.getExpertise().size(); // read the lazy collections while the session is open
            loaded.getLinks().size();
            if (loaded.getStage() != null) {
                loaded.getStage().getName();
            }
            if (loaded.getSector() != null) {
                loaded.getSector().getName();
            }
            return loaded;
        });
    }

    /** The links of a stored mentor, read in their own transaction (the collection is lazy). */
    private List<MentorLink> linksOf(UUID id) {
        return tx.execute(status -> List.copyOf(mentors.findById(id).orElseThrow().getLinks()));
    }

    // ---- round trips -----------------------------------------------------------------------------

    @Test
    void aMentorWithThreeTags_roundTrips() {
        Mentor loaded = saveAndReload(aMentor().named("Asha Rao").withHeadline("CTO at Acme")
                .withCalcomUrl("https://cal.com/asha").withPhoto("https://cdn.example/asha.png")
                .withBio("Built three startups").withExperience("15 years in SaaS")
                .withTags(fundraising, gtm, hiring).build());

        assertThat(loaded.getId()).isNotNull();
        assertThat(loaded.getName()).isEqualTo("Asha Rao");
        assertThat(loaded.getHeadline()).isEqualTo("CTO at Acme");
        assertThat(loaded.getCalcomUrl()).isEqualTo("https://cal.com/asha");
        assertThat(loaded.getPhotoUrl()).isEqualTo("https://cdn.example/asha.png");
        assertThat(loaded.getBio()).isEqualTo("Built three startups");
        assertThat(loaded.getExperience()).isEqualTo("15 years in SaaS");
        assertThat(loaded.getExpertise()).extracting(ExpertiseTag::getName)
                .containsExactlyInAnyOrder("Fundraising", "Go-to-market", "Hiring");
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
    }

    @Test
    void aNewMentor_isStoredPendingAndUnpublished_withNullOptionalFields() {
        Mentor loaded = saveAndReload(aMentor().build());

        assertThat(loaded.getStatus()).isEqualTo(MentorStatus.PENDING);
        assertThat(loaded.isPublished()).isFalse();
        assertThat(loaded.getStage()).isNull();
        assertThat(loaded.getSector()).isNull();
        assertThat(loaded.getPhotoUrl()).isNull();
        assertThat(loaded.getBio()).isNull();
        assertThat(loaded.getExpertise()).isEmpty();
        assertThat(loaded.getLinks()).isEmpty();
    }

    @Test
    void aSeededMentor_isStoredApprovedAndPublished() {
        Mentor loaded = saveAndReload(Mentor.seeded("T-Hub Mentor", "Partner at VC", "https://cal.com/vc"));

        assertThat(loaded.getStatus()).isEqualTo(MentorStatus.APPROVED);
        assertThat(loaded.isPublished()).isTrue();
    }

    @Test
    void links_roundTrip_inTheirOrder_andCanBeReplaced() {
        Mentor mentor = aMentor().withLink("LinkedIn", "https://linkedin.example/asha")
                .withLink("Website", "https://asha.example").withLink("Blog", "https://blog.example").build();
        UUID id = saveAndReload(mentor).getId();
        assertThat(linksOf(id))
                .containsExactly(new MentorLink("LinkedIn", "https://linkedin.example/asha"),
                        new MentorLink("Website", "https://asha.example"), new MentorLink("Blog", "https://blog.example"));

        tx.executeWithoutResult(s -> mentors.findById(id).orElseThrow()
                .replaceLinks(List.of(new MentorLink("Only", "https://only.example"))));

        assertThat(linksOf(id)).containsExactly(new MentorLink("Only", "https://only.example"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_link WHERE mentor_id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    @Test
    void stageAndSector_roundTrip() {
        Stage stage = stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        Sector sector = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);

        Mentor loaded = saveAndReload(aMentor().forStage(stage).forSector(sector).build());

        assertThat(loaded.getStage().getId()).isEqualTo(stage.getId());
        assertThat(loaded.getSector().getId()).isEqualTo(sector.getId());
    }

    @Test
    void changingTheTags_updatesTheJoinTable() {
        UUID id = saveAndReload(aMentor().withTags(fundraising, gtm).build()).getId();

        tx.executeWithoutResult(s -> {
            Mentor mentor = mentors.findById(id).orElseThrow();
            mentor.removeExpertise(gtm);
            mentor.addExpertise(hiring);
        });

        Set<String> names = jdbc.queryForList("SELECT t.name FROM mentor_expertise me JOIN expertise_tag t "
                + "ON t.id = me.tag_id WHERE me.mentor_id = ?", String.class, id).stream().collect(Collectors.toSet());
        assertThat(names).containsExactlyInAnyOrder("Fundraising", "Hiring");
    }

    // ---- tags ------------------------------------------------------------------------------------

    @Test
    void aTagCanBeLookedUpByName_ignoringCase() {
        assertThat(tags.findByNameIgnoreCase("go-to-market")).get().extracting(ExpertiseTag::getId)
                .isEqualTo(gtm.getId());
        assertThat(tags.findByNameIgnoreCase("FUNDRAISING")).isPresent();
        assertThat(tags.findByNameIgnoreCase("Nothing like this")).isEmpty();
    }

    @Test
    void tagNames_areUniqueIgnoringCase() {
        assertThatThrownBy(() -> tags.saveAndFlush(new ExpertiseTag("fundraising")))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("expertise_tag_name_unique");
    }

    @Test
    void oneTag_isSharedByManyMentors() {
        Mentor first = mentors.saveAndFlush(aMentor().withTags(fundraising).build());
        Mentor second = mentors.saveAndFlush(aMentor().withTags(fundraising, gtm).build());

        assertThat(jdbc.queryForList("SELECT mentor_id FROM mentor_expertise WHERE tag_id = ?", UUID.class,
                fundraising.getId())).containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(tags.count()).isEqualTo(3); // no tag was duplicated
    }

    @Test
    void aTagThatMentorsUse_cannotBeDeleted() {
        mentors.saveAndFlush(aMentor().withTags(fundraising).build());

        assertThatThrownBy(() -> jdbc.update("DELETE FROM expertise_tag WHERE id = ?", fundraising.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("DELETE FROM expertise_tag WHERE id = ?", hiring.getId()); // an unused one is fine
    }

    @Test
    void deletingAMentor_removesItsLinksAndTagLinks_butNotTheTags() {
        UUID id = saveAndReload(aMentor().withTags(fundraising, gtm).withLink("LinkedIn", "https://l.example").build())
                .getId();

        mentors.deleteById(id);
        mentors.flush();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_expertise WHERE mentor_id = ?", Integer.class, id))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_link WHERE mentor_id = ?", Integer.class, id))
                .isZero();
        assertThat(tags.count()).isEqualTo(3);
    }

    // ---- the database refuses bad rows -----------------------------------------------------------

    private void insertMentor(String calcomUrl, String status, boolean published) {
        jdbc.update("INSERT INTO mentor (name, headline, calcom_url, status, published) VALUES ('n', 'h', ?, ?, ?)",
                calcomUrl, status, published);
    }

    @Test
    void theDatabaseRefusesAMentorWithoutACalcomUrl_aNameOrAHeadline() {
        assertThatThrownBy(() -> insertMentor(null, "PENDING", false)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO mentor (name, calcom_url) VALUES ('n', 'https://c')"))
                .isInstanceOf(DataIntegrityViolationException.class); // no headline
        assertThatThrownBy(() -> jdbc.update("INSERT INTO mentor (headline, calcom_url) VALUES ('h', 'https://c')"))
                .isInstanceOf(DataIntegrityViolationException.class); // no name
    }

    @Test
    void theDatabaseRefusesAnUnknownStatus() {
        assertThatThrownBy(() -> insertMentor("https://c", "MAYBE", false))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("status_check");
        for (MentorStatus status : MentorStatus.values()) {
            insertMentor("https://c", status.name(), false); // every value of the enum is accepted
        }
    }

    @Test
    void theDatabaseRefusesAPublishedMentorThatIsNotApproved() {
        for (String status : List.of("PENDING", "REJECTED", "SEEDED")) {
            assertThatThrownBy(() -> insertMentor("https://c", status, true))
                    .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("published_requires_approval");
        }
        insertMentor("https://c", "APPROVED", true); // approved and published is the one allowed combination
        insertMentor("https://c", "REJECTED", false);
    }

    @Test
    void theDatabaseRefusesAnUnknownStageSectorOrTag() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO mentor (name, headline, calcom_url, stage_id) "
                + "VALUES ('n', 'h', 'https://c', ?)", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        UUID mentorId = mentors.saveAndFlush(aMentor().build()).getId();
        assertThatThrownBy(() -> jdbc.update("INSERT INTO mentor_expertise (mentor_id, tag_id) VALUES (?, ?)",
                mentorId, UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aStageOrSectorInUse_cannotBeDeleted() {
        Stage stage = stages.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        mentors.saveAndFlush(aMentor().forStage(stage).build());

        assertThatThrownBy(() -> jdbc.update("DELETE FROM stage WHERE id = ?", stage.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- indexes ---------------------------------------------------------------------------------

    @Test
    void theIndexOnTagId_exists_forTheMultiSelectFilter() {
        List<String> indexes = jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'mentor_expertise'", String.class);

        assertThat(indexes).contains("idx_mentor_expertise_tag_id");
    }
}
