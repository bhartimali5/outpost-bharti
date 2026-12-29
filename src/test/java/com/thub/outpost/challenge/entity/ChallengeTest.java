package com.thub.outpost.challenge.entity;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;

import com.thub.outpost.lookup.entity.Sector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The has_detail rule of a challenge, with no Spring and no database. */
class ChallengeTest {

    private final Sector sector = new Sector("AgriTech", 1);

    @Test
    void aNewChallenge_isAnOpenDraftWithNoDetail() {
        Challenge challenge = aChallenge(sector).build();

        assertThat(challenge.getStatus()).isEqualTo(ChallengeStatus.OPEN);
        assertThat(challenge.isPublished()).isFalse();
        assertThat(challenge.hasDetail()).isFalse();
    }

    @Test
    void hasDetail_isTrueExactlyWhenTheProblemStatementHasText() {
        Challenge challenge = aChallenge(sector).build();

        challenge.setProblemStatement("Spoilage in the cold chain is 20%");
        assertThat(challenge.hasDetail()).isTrue();

        challenge.setProblemStatement(null);
        assertThat(challenge.hasDetail()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   \n\t "})
    void aBlankProblemStatement_isStoredAsNull_andMeansNoDetail(String blank) {
        Challenge challenge = aChallenge(sector).withDetail("Real statement").build();
        assertThat(challenge.hasDetail()).isTrue();

        challenge.setProblemStatement(blank);

        assertThat(challenge.getProblemStatement()).isNull();
        assertThat(challenge.hasDetail()).isFalse();
    }

    @Test
    void theOtherDetailFields_doNotMakeADetailOnTheirOwn() {
        Challenge challenge = aChallenge(sector).build();
        challenge.setLookingFor("Something");
        challenge.setEligibility("Anyone");
        challenge.setTimeline("Soon");
        challenge.setOfferType(OfferType.POC);

        assertThat(challenge.hasDetail()).isFalse(); // only the problem statement counts
    }
}
