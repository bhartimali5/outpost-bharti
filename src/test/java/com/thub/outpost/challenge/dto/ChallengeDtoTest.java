package com.thub.outpost.challenge.dto;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.lookup.entity.Sector;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The shapes of the challenge DTOs: what the JSON contains, with no Spring and no database. */
class ChallengeDtoTest {

    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    private final Sector sector = new Sector("AgriTech", 1);

    private static List<String> componentNames(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    @Test
    void request_turnsBlankOptionalTextIntoNull_andTrimsTheRest() {
        ChallengeRequest request = new ChallengeRequest("Tata", "  ", "Title", java.util.UUID.randomUUID(), "Theme",
                LocalDate.of(2027, 1, 1), "https://x.example", "  ", " Looking ", "", "\n", null, null);

        assertThat(request.corporateLogoUrl()).isNull();
        assertThat(request.problemStatement()).isNull();
        assertThat(request.lookingFor()).isEqualTo("Looking");
        assertThat(request.eligibility()).isNull();
        assertThat(request.timeline()).isNull();
    }

    @Test
    void card_hasOnlyTheCardFields_nothingInternalOrHeavy() {
        assertThat(componentNames(ChallengeCardResponse.class)).containsExactly("id", "corporateName", "logoUrl", "title",
                "sector", "theme", "deadline", "status", "hasDetail");
    }

    @Test
    void detail_neverExposesAdminOnlyFields() {
        assertThat(componentNames(ChallengeDetailResponse.class))
                .doesNotContain("published", "createdAt", "updatedAt");
    }

    @Test
    void detail_withoutAProblemStatement_leavesTheDetailKeysOut_evenIfOtherFieldsWereStored() throws Exception {
        Challenge challenge = aChallenge(sector).build();
        challenge.setEligibility("stored but hidden");
        challenge.setTimeline("stored but hidden");

        JsonNode body = json.valueToTree(ChallengeDetailResponse.from(withSector(challenge)));

        assertThat(body.get("hasDetail").asBoolean()).isFalse();
        assertThat(body.has("problemStatement")).isFalse();
        assertThat(body.has("lookingFor")).isFalse();
        assertThat(body.has("eligibility")).isFalse();
        assertThat(body.has("timeline")).isFalse();
        assertThat(body.has("offerType")).isFalse();
        assertThat(body.has("applyUrl")).isTrue();
    }

    @Test
    void detail_withAProblemStatement_hasTheSectionAndOmitsOnlyTheEmptyFields() {
        Challenge challenge = aChallenge(sector).withDetail("A problem").build();
        challenge.setTimeline(null);

        JsonNode body = json.valueToTree(ChallengeDetailResponse.from(withSector(challenge)));

        assertThat(body.get("problemStatement").asText()).isEqualTo("A problem");
        assertThat(body.get("lookingFor").asText()).isEqualTo("A working prototype");
        assertThat(body.get("offerType").asText()).isEqualTo("PILOT");
        assertThat(body.has("timeline")).isFalse();
    }

    private Challenge withSector(Challenge challenge) {
        org.springframework.test.util.ReflectionTestUtils.setField(sector, "id", java.util.UUID.randomUUID());
        return challenge;
    }
}
