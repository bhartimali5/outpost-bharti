package com.thub.outpost.challenge.service;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.challenge.dto.ChallengeRequest;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The rules in ChallengeAdminService, with no Spring and no database. The Clock is fixed just after midnight in India
 * on 2026-10-01, which is still 2026-09-30 in UTC: the business date must be the India one.
 */
@ExtendWith(MockitoExtension.class)
class ChallengeAdminServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-30T19:00:00Z"), IST); // 2026-10-01 00:30 IST
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 1);

    @Mock
    ChallengeRepository challenges;
    @Mock
    SectorRepository sectors;

    ChallengeAdminService service;
    Sector sector;

    @BeforeEach
    void setUp() {
        service = new ChallengeAdminService(challenges, sectors, CLOCK);
        sector = new Sector("AgriTech", 1);
        ReflectionTestUtils.setField(sector, "id", UUID.randomUUID());
    }

    private ChallengeRequest request(LocalDate deadline, String problem, String looking, ChallengeStatus status) {
        return new ChallengeRequest("Tata", null, "Title", sector.getId(), "Theme", deadline,
                "https://tata.example/apply", problem, looking, null, null, null, status);
    }

    private List<String> fieldsOf(ValidationException e) {
        return e.getErrors().stream().map(FieldIssue::field).toList();
    }

    @Test
    void today_isTheIndiaDate_soADeadlineOfTodayIsAccepted_andYesterdayIsNot() {
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));
        when(challenges.saveAndFlush(any(Challenge.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.create(request(TODAY, null, null, null)).deadline()).isEqualTo(TODAY);

        assertThatThrownBy(() -> service.create(request(TODAY.minusDays(1), null, null, null)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(fieldsOf(e)).containsExactly("deadline"));
    }

    @Test
    void detail_isAllOrNothing() {
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));

        assertThatThrownBy(() -> service.create(request(TODAY, "Problem", null, null)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(fieldsOf(e)).containsExactly("lookingFor"));
        assertThatThrownBy(() -> service.create(request(TODAY, null, "Looking", null)))
                .isInstanceOfSatisfying(ValidationException.class,
                        e -> assertThat(fieldsOf(e)).containsExactly("problemStatement"));
        verify(challenges, never()).saveAndFlush(any());
    }

    @Test
    void update_refusesToReopenAClosedChallenge_beforeLookingAtAnythingElse() {
        Challenge closed = aChallenge(sector).closed().build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(closed));

        assertThatThrownBy(() -> service.update(id, request(TODAY, null, null, ChallengeStatus.OPEN)))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("CHALLENGE_CLOSED"));
        assertThat(closed.getStatus()).isEqualTo(ChallengeStatus.CLOSED);
        verify(challenges, never()).saveAndFlush(any());
    }

    @Test
    void update_checksThePastOnlyWhenTheDeadlineChanges() {
        LocalDate stale = TODAY.minusDays(10);
        Challenge challenge = aChallenge(sector).withDeadline(stale).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.update(id, request(stale, null, null, null)).deadline()).isEqualTo(stale);
        assertThatThrownBy(() -> service.update(id, request(TODAY.minusDays(1), null, null, null)))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void closeAndPublish_flipTheFlags() {
        Challenge challenge = aChallenge(sector).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.close(id).status()).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(service.publish(id).published()).isTrue();
        assertThat(service.unpublish(id).published()).isFalse();
    }

    @Test
    void anUnknownId_is404() {
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.close(id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(NotFoundException.class);
    }

    // ---- OP-035: the rest of the admin rules ------------------------------------------------------

    @Test
    void create_collectsEveryProblemAtOnce_andSavesNothing() {
        UUID unknown = UUID.randomUUID();
        when(sectors.findById(unknown)).thenReturn(Optional.empty());
        ChallengeRequest bad = new ChallengeRequest("Tata", null, "Title", unknown, "Theme", TODAY.minusDays(1),
                "https://tata.example/apply", "Problem", null, null, null, null, null);

        assertThatThrownBy(() -> service.create(bad)).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(fieldsOf(e)).containsExactlyInAnyOrder("sectorId", "deadline", "lookingFor"));
        verify(challenges, never()).saveAndFlush(any());
    }

    @Test
    void create_withADeactivatedSector_isRefused() {
        sector.update("AgriTech", 1, false);
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));

        assertThatThrownBy(() -> service.create(request(TODAY, null, null, null)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(fieldsOf(e)).containsExactly("sectorId"));
    }

    @Test
    void create_makesAnOpenDraft_trimsText_andComputesHasDetail() {
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));
        when(challenges.saveAndFlush(any(Challenge.class))).thenAnswer(call -> call.getArgument(0));
        ChallengeRequest withDetail = new ChallengeRequest("  Tata  ", "  ", " Title ", sector.getId(), " Theme ", TODAY,
                "https://tata.example/apply", " Problem ", " Looking ", null, null, null, ChallengeStatus.CLOSED);

        var response = service.create(withDetail);

        assertThat(response.corporateName()).isEqualTo("Tata");
        assertThat(response.title()).isEqualTo("Title");
        assertThat(response.theme()).isEqualTo("Theme");
        assertThat(response.corporateLogoUrl()).isNull(); // blank counts as not given
        assertThat(response.hasDetail()).isTrue();
        assertThat(response.published()).isFalse();
        assertThat(response.status()).isEqualTo(ChallengeStatus.OPEN); // a status on create is ignored
    }

    @Test
    void update_toTheSameSector_neverLooksItUp_soADeactivatedSectorIsKept() {
        sector.update("AgriTech", 1, false);
        Challenge challenge = aChallenge(sector).withDeadline(TODAY).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.update(id, request(TODAY, null, null, null)).sector().id()).isEqualTo(sector.getId());
        verify(sectors, never()).findById(any());
    }

    @Test
    void update_toADifferentDeactivatedSector_isRefused_andNothingChanges() {
        Sector other = new Sector("FinTech", 2);
        ReflectionTestUtils.setField(other, "id", UUID.randomUUID());
        other.update("FinTech", 2, false);
        Challenge challenge = aChallenge(sector).titled("Before").withDeadline(TODAY).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(sectors.findById(other.getId())).thenReturn(Optional.of(other));
        ChallengeRequest toOther = new ChallengeRequest("Tata", null, "After", other.getId(), "Theme", TODAY,
                "https://tata.example/apply", null, null, null, null, null, null);

        assertThatThrownBy(() -> service.update(id, toOther)).isInstanceOf(ValidationException.class);
        assertThat(challenge.getTitle()).isEqualTo("Before");
        verify(challenges, never()).saveAndFlush(any());
    }

    @Test
    void update_canAddAndRemoveTheDetailSection_andHasDetailFollows() {
        Challenge challenge = aChallenge(sector).withDeadline(TODAY).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.update(id, request(TODAY, "Problem", "Looking", null)).hasDetail()).isTrue();
        assertThat(service.update(id, request(TODAY, null, null, null)).hasDetail()).isFalse();
        assertThat(challenge.getLookingFor()).isNull(); // a left-out field is cleared (full replace)
    }

    @Test
    void update_neverChangesPublished() {
        Challenge challenge = aChallenge(sector).withDeadline(TODAY).published().build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.update(id, request(TODAY, null, null, null)).published()).isTrue();
    }

    @Test
    void update_canCloseAnOpenChallenge_andAClosedOneStaysClosedWhenTheRequestSaysClosed() {
        Challenge challenge = aChallenge(sector).withDeadline(TODAY).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.update(id, request(TODAY, null, null, ChallengeStatus.OPEN)).status())
                .isEqualTo(ChallengeStatus.OPEN);
        assertThat(service.update(id, request(TODAY, null, null, ChallengeStatus.CLOSED)).status())
                .isEqualTo(ChallengeStatus.CLOSED);
        assertThat(service.update(id, request(TODAY, null, null, ChallengeStatus.CLOSED)).status())
                .isEqualTo(ChallengeStatus.CLOSED);
        assertThat(service.update(id, request(TODAY, null, null, null)).status()).isEqualTo(ChallengeStatus.CLOSED);
    }

    @Test
    void close_isIdempotent_andLeavesPublishedAlone() {
        Challenge challenge = aChallenge(sector).published().build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        service.close(id);
        var again = service.close(id);

        assertThat(again.status()).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(again.published()).isTrue();
    }

    @Test
    void publishAndUnpublish_neverChangeTheStatus_soAClosedChallengeCanBePublished() {
        Challenge challenge = aChallenge(sector).closed().build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));
        when(challenges.saveAndFlush(challenge)).thenReturn(challenge);

        assertThat(service.publish(id).status()).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(service.unpublish(id).status()).isEqualTo(ChallengeStatus.CLOSED);
    }

    @Test
    void delete_removesTheLoadedChallenge() {
        Challenge challenge = aChallenge(sector).build();
        UUID id = UUID.randomUUID();
        when(challenges.findById(id)).thenReturn(Optional.of(challenge));

        service.delete(id);

        verify(challenges).delete(challenge);
    }

    @Test
    void list_refusesASortFieldThatIsNotWhitelisted_andAPageThatIsTooBig() {
        assertThatThrownBy(() -> service.list(null, null, org.springframework.data.domain.PageRequest.of(0, 20,
                org.springframework.data.domain.Sort.by("applyUrl")))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.list(null, null, org.springframework.data.domain.PageRequest.of(0, 51)))
                .isInstanceOf(ValidationException.class);
        verify(challenges, never()).findAll(any(org.springframework.data.jpa.domain.Specification.class),
                any(org.springframework.data.domain.Pageable.class));
    }
}
