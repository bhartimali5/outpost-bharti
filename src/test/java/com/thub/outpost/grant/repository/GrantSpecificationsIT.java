package com.thub.outpost.grant.repository;

import static com.thub.outpost.grant.repository.GrantSpecifications.forFilter;
import static com.thub.outpost.grant.repository.GrantSpecifications.hasIssuingBodyType;
import static com.thub.outpost.grant.repository.GrantSpecifications.hasSector;
import static com.thub.outpost.grant.repository.GrantSpecifications.hasStage;
import static com.thub.outpost.grant.repository.GrantSpecifications.hasType;
import static com.thub.outpost.grant.repository.GrantSpecifications.inAmountBand;
import static com.thub.outpost.grant.repository.GrantSpecifications.isNotExpired;
import static com.thub.outpost.grant.repository.GrantSpecifications.isPublished;
import static com.thub.outpost.grant.repository.GrantSpecifications.matchesDeadline;
import static com.thub.outpost.grant.repository.GrantSpecifications.matchesKeyword;
import static com.thub.outpost.support.GrantBuilder.aGrant;
import static org.assertj.core.api.Assertions.assertThat;

import com.thub.outpost.grant.dto.AmountBand;
import com.thub.outpost.grant.dto.DeadlineFilter;
import com.thub.outpost.grant.dto.GrantFilter;
import com.thub.outpost.grant.entity.Grant;
import com.thub.outpost.grant.entity.GrantType;
import com.thub.outpost.grant.entity.IssuingBodyType;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Each Specification on its own, straight through the repository against a real Postgres: no HTTP, no service.
 * If a filter breaks, the failing test here names the exact Specification, instead of an endpoint test that only
 * says "the listing returned the wrong grants".
 *
 * The deadline Specifications take "today" as a parameter, so these tests pass a fixed date and need no Clock.
 */
class GrantSpecificationsIT extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @Autowired
    GrantRepository grants;
    @Autowired
    StageRepository stageRepository;
    @Autowired
    SectorRepository sectorRepository;
    @Autowired
    TestDataCleaner cleaner;

    Stage stageA;
    Stage stageB;
    Sector sectorA;
    Sector sectorB;

    @BeforeEach
    void setUp() {
        cleaner.clean("grant");
        List<Stage> stages = stageRepository.findAll();
        List<Sector> sectors = sectorRepository.findAll();
        stageA = stages.get(0);
        stageB = stages.get(1);
        sectorA = sectors.get(0);
        sectorB = sectors.get(1);
    }

    // ---- visibility ------------------------------------------------------------------------------

    @Test
    void isPublished_excludesDrafts() {
        save(aGrant().named("Published").published());
        save(aGrant().named("Draft"));
        save(aGrant().named("Published, expired").published().expired());

        assertThat(names(isPublished())).containsExactlyInAnyOrder("Published", "Published, expired");
    }

    @Test
    void isNotExpired_excludesExpiredGrants() {
        save(aGrant().named("Active"));
        save(aGrant().named("Expired").expired());

        assertThat(names(isNotExpired())).containsExactly("Active");
    }

    // ---- keyword ---------------------------------------------------------------------------------

    @Test
    void matchesKeyword_searchesNameIssuingBodyAndSummary_ignoringCase() {
        save(aGrant().named("Women Scheme"));
        save(aGrant().named("By body").issuedBy("Women's Commission", IssuingBodyType.STATE));
        save(aGrant().named("By summary").withSummary("Support for WOMEN founders"));
        save(aGrant().named("Elsewhere only").withEligibility("women only").withHowToApply("women"));
        save(aGrant().named("Unrelated"));

        assertThat(names(matchesKeyword("women"))).containsExactlyInAnyOrder("Women Scheme", "By body", "By summary");
    }

    @Test
    void matchesKeyword_trimsTheText_andMatchesPartsOfWords() {
        save(aGrant().named("Entrepreneurship Fund"));

        assertThat(names(matchesKeyword("  preneur  "))).containsExactly("Entrepreneurship Fund");
    }

    @Test
    void matchesKeyword_treatsLikeWildcardsAndBackslashLiterally() {
        save(aGrant().named("100% subsidy"));
        save(aGrant().named("1000 subsidy"));
        save(aGrant().named("A_B"));
        save(aGrant().named("AXB"));
        save(aGrant().named("C:\\path"));

        assertThat(names(matchesKeyword("100%"))).containsExactly("100% subsidy");
        assertThat(names(matchesKeyword("a_b"))).containsExactly("A_B");
        assertThat(names(matchesKeyword("\\"))).containsExactly("C:\\path");
    }

    // ---- simple equality filters -----------------------------------------------------------------

    @Test
    void hasIssuingBodyType_matchesOnlyThatType() {
        save(aGrant().named("Central").issuedBy("DPIIT", IssuingBodyType.CENTRAL));
        save(aGrant().named("State").issuedBy("T-State", IssuingBodyType.STATE));
        save(aGrant().named("Other").issuedBy("Foundation", IssuingBodyType.OTHER));

        assertThat(names(hasIssuingBodyType(IssuingBodyType.OTHER))).containsExactly("Other");
    }

    @Test
    void hasType_matchesOnlyThatType() {
        for (GrantType type : GrantType.values()) {
            save(aGrant().named(type.name()).ofType(type));
        }

        assertThat(names(hasType(GrantType.INCENTIVE))).containsExactly("INCENTIVE");
    }

    // ---- many-to-many filters --------------------------------------------------------------------

    @Test
    void hasStage_returnsEachMatchingGrantOnce_andCountsItOnce() {
        save(aGrant().named("Both").withStages(stageA, stageB));
        save(aGrant().named("A only").withStages(stageA));
        save(aGrant().named("B only").withStages(stageB));
        save(aGrant().named("None"));

        assertThat(names(hasStage(stageA.getId()))).containsExactlyInAnyOrder("Both", "A only");
        assertThat(grants.count(hasStage(stageA.getId()))).isEqualTo(2);
    }

    @Test
    void hasSector_returnsEachMatchingGrantOnce_andCountsItOnce() {
        save(aGrant().named("Both").withSectors(sectorA, sectorB));
        save(aGrant().named("B only").withSectors(sectorB));

        assertThat(names(hasSector(sectorB.getId()))).containsExactlyInAnyOrder("Both", "B only");
        assertThat(grants.count(hasSector(sectorB.getId()))).isEqualTo(2);
    }

    @Test
    void hasStage_withAnIdNoGrantUses_matchesNothing() {
        save(aGrant().withStages(stageA));

        assertThat(names(hasStage(UUID.randomUUID()))).isEmpty();
    }

    @Test
    void distinctStillPagesCorrectly() {
        for (int i = 1; i <= 5; i++) {
            save(aGrant().named("Grant " + i).withStages(stageA, stageB));
        }
        Pageable firstTwo = PageRequest.of(0, 2, Sort.by("name"));

        var page = grants.findAll(hasStage(stageA.getId()), firstTwo);

        assertThat(page.getContent()).extracting(Grant::getName).containsExactly("Grant 1", "Grant 2");
        assertThat(page.getTotalElements()).isEqualTo(5);
    }

    // ---- amount bands ----------------------------------------------------------------------------

    @Test
    void inAmountBand_placesEachAmountInExactlyOneBand() {
        long[] amounts = {0, 999_999, 1_000_000, 4_999_999, 5_000_000, 9_999_999, 10_000_000, 500_000_000};
        for (long amount : amounts) {
            save(aGrant().named(String.valueOf(amount)).withAmountMax(amount));
        }
        save(aGrant().named("no amount"));

        assertThat(names(inAmountBand(AmountBand.UNDER_10L))).containsExactlyInAnyOrder("0", "999999");
        assertThat(names(inAmountBand(AmountBand.FROM_10L_TO_50L))).containsExactlyInAnyOrder("1000000", "4999999");
        assertThat(names(inAmountBand(AmountBand.FROM_50L_TO_1CR))).containsExactlyInAnyOrder("5000000", "9999999");
        assertThat(names(inAmountBand(AmountBand.OVER_1CR))).containsExactlyInAnyOrder("10000000", "500000000");
    }

    // ---- deadline buckets ------------------------------------------------------------------------

    @Test
    void matchesDeadline_buckets() {
        save(aGrant().named("passed").withDeadline(TODAY.minusDays(1)));
        save(aGrant().named("today").withDeadline(TODAY));
        save(aGrant().named("month end").withDeadline(LocalDate.of(2026, 6, 30)));
        save(aGrant().named("next month").withDeadline(LocalDate.of(2026, 7, 1)));
        save(aGrant().named("rolling").rolling());

        assertThat(names(matchesDeadline(DeadlineFilter.OPEN_NOW, TODAY)))
                .containsExactlyInAnyOrder("today", "month end", "next month", "rolling");
        assertThat(names(matchesDeadline(DeadlineFilter.CLOSING_THIS_MONTH, TODAY)))
                .containsExactlyInAnyOrder("today", "month end");
        assertThat(names(matchesDeadline(DeadlineFilter.ROLLING, TODAY))).containsExactly("rolling");
    }

    @Test
    void closingThisMonth_onTheLastDayOfAMonth_meansJustToday() {
        LocalDate lastDay = LocalDate.of(2026, 2, 28);
        save(aGrant().named("today").withDeadline(lastDay));
        save(aGrant().named("tomorrow").withDeadline(lastDay.plusDays(1)));

        assertThat(names(matchesDeadline(DeadlineFilter.CLOSING_THIS_MONTH, lastDay))).containsExactly("today");
    }

    // ---- forFilter: the combination the listing uses ---------------------------------------------

    @Test
    void forFilter_withNoFilters_isThePublishedNotExpiredDefaultView() {
        save(aGrant().named("visible").published());
        save(aGrant().named("draft"));
        save(aGrant().named("expired").published().expired());

        assertThat(names(forFilter(filter(null, null, null, null), TODAY))).containsExactly("visible");
    }

    @Test
    void forFilter_includeExpired_addsExpiredButNeverDrafts() {
        save(aGrant().named("visible").published());
        save(aGrant().named("expired").published().expired());
        save(aGrant().named("expired draft").expired());

        GrantFilter includeExpired = new GrantFilter(null, null, null, null, null, null, null, true);
        assertThat(names(forFilter(includeExpired, TODAY))).containsExactlyInAnyOrder("visible", "expired");
    }

    @Test
    void forFilter_combinesEverySetFilterWithAnd() {
        save(aGrant().named("match").published().withSummary("for women").ofType(GrantType.SCHEME)
                .issuedBy("T-State", IssuingBodyType.STATE).withStages(stageA).withSectors(sectorA)
                .withAmountMax(2_000_000).withDeadline(TODAY.plusDays(3)));
        save(aGrant().named("wrong sector").published().withSummary("for women").ofType(GrantType.SCHEME)
                .issuedBy("T-State", IssuingBodyType.STATE).withStages(stageA).withSectors(sectorB)
                .withAmountMax(2_000_000).withDeadline(TODAY.plusDays(3)));
        save(aGrant().named("wrong band").published().withSummary("for women").ofType(GrantType.SCHEME)
                .issuedBy("T-State", IssuingBodyType.STATE).withStages(stageA).withSectors(sectorA)
                .withAmountMax(20_000_000).withDeadline(TODAY.plusDays(3)));
        save(aGrant().named("wrong deadline").published().withSummary("for women").ofType(GrantType.SCHEME)
                .issuedBy("T-State", IssuingBodyType.STATE).withStages(stageA).withSectors(sectorA)
                .withAmountMax(2_000_000).withDeadline(TODAY.plusMonths(2)));

        GrantFilter all = new GrantFilter("WOMEN", IssuingBodyType.STATE, GrantType.SCHEME, stageA.getId(),
                sectorA.getId(), AmountBand.FROM_10L_TO_50L, DeadlineFilter.CLOSING_THIS_MONTH, null);
        assertThat(names(forFilter(all, TODAY))).containsExactly("match");
    }

    @Test
    void forFilter_ignoresABlankKeyword() {
        save(aGrant().named("a").published());
        save(aGrant().named("b").published());

        assertThat(names(forFilter(filter("   ", null, null, null), TODAY))).hasSize(2);
    }

    // ---- derived queries -------------------------------------------------------------------------

    @Test
    void derivedStatusQueries_matchTheirStatus() {
        save(aGrant().named("draft"));
        save(aGrant().named("published").published());
        save(aGrant().named("expired").published().expired());
        save(aGrant().named("expired draft").expired());
        Pageable all = PageRequest.of(0, 50);

        assertThat(grants.findByPublishedFalseAndExpiredFalse(all)).extracting(Grant::getName).containsExactly("draft");
        assertThat(grants.findByPublishedTrueAndExpiredFalse(all)).extracting(Grant::getName).containsExactly("published");
        assertThat(grants.findByExpiredTrue(all)).extracting(Grant::getName)
                .containsExactlyInAnyOrder("expired", "expired draft");
    }

    @Test
    void findByIdAndPublishedTrue_findsPublishedGrantsOnly() {
        UUID published = save(aGrant().published().expired());
        UUID draft = save(aGrant());

        assertThat(grants.findByIdAndPublishedTrue(published)).isPresent();
        assertThat(grants.findByIdAndPublishedTrue(draft)).isEmpty();
        assertThat(grants.findByIdAndPublishedTrue(UUID.randomUUID())).isEmpty();
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private UUID save(com.thub.outpost.support.GrantBuilder builder) {
        return grants.save(builder.build()).getId();
    }

    private List<String> names(Specification<Grant> spec) {
        return grants.findAll(spec).stream().map(Grant::getName).toList();
    }

    private static GrantFilter filter(String q, IssuingBodyType bodyType, GrantType type, UUID stageId) {
        return new GrantFilter(q, bodyType, type, stageId, null, null, null, null);
    }
}
