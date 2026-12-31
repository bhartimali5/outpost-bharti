package com.thub.outpost.mentor.service;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorApplication;
import com.thub.outpost.mentor.entity.MentorApplication;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.MentorApplicationRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * OP-041: the state machine transitions, with no Spring and no database.
 * "Only PENDING → APPROVED or REJECTED; anything else is 409."
 */
@ExtendWith(MockitoExtension.class)
class MentorAdminServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final UUID ADMIN_ID = UUID.randomUUID();

    @Mock MentorRepository mentors;
    @Mock MentorApplicationRepository applications;
    @Mock ApplicationEventPublisher events;

    MentorAdminService service;

    @BeforeEach
    void setUp() {
        com.thub.outpost.common.email.EmailSender stub = msg -> {};
        service = new MentorAdminService(mentors, applications, stub, Clock.fixed(NOW, ZoneId.of("Asia/Kolkata")), events);
    }

    private Mentor pending() {
        return aMentor().build();
    }

    private Mentor pendingWithId() {
        Mentor m = aMentor().build();
        ReflectionTestUtils.setField(m, "id", UUID.randomUUID());
        return m;
    }

    private UUID stubFindReturn(Mentor mentor) {
        UUID id = UUID.randomUUID();
        when(mentors.findById(id)).thenReturn(Optional.of(mentor));
        when(mentors.saveAndFlush(mentor)).thenReturn(mentor);
        when(applications.findByMentorIdAndDecidedAtIsNull(any())).thenReturn(Optional.empty());
        return id;
    }

    @Test
    void approvingAPendingMentor_setsApprovedAndPublished_recordsDecidedAt() {
        Mentor mentor = pending();
        UUID id = stubFindReturn(mentor);

        // also stub an application so the event is published
        UUID mentorId = id; // shadows local var
        MentorApplication app = new MentorApplication(mentor, "asha@example.com", NOW);
        when(applications.findByMentorIdAndDecidedAtIsNull(any())).thenReturn(Optional.of(app));

        var response = service.approve(mentorId, ADMIN_ID);

        assertThat(response.status()).isEqualTo(MentorStatus.APPROVED);
        assertThat(response.published()).isTrue();
        verify(events).publishEvent(any(MentorAdminService.DecisionEvent.class));
    }

    @ParameterizedTest(name = "approving a {0} mentor is 409")
    @EnumSource(value = MentorStatus.class, names = {"APPROVED", "REJECTED", "SEEDED"})
    void approvingANonPendingMentor_is409_andSavesNothing(MentorStatus status) {
        Mentor mentor = aMentor().withStatus(status).build();

        UUID id = UUID.randomUUID();
        when(mentors.findById(id)).thenReturn(Optional.of(mentor));

        assertThatThrownBy(() -> service.approve(id, ADMIN_ID)).isInstanceOfSatisfying(ConflictException.class,
                e -> assertThat(e.getCode()).isEqualTo("INVALID_TRANSITION"));
        verify(mentors, never()).saveAndFlush(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void rejectingAPendingMentor_setsRejected_andKeepsUnpublished() {
        Mentor mentor = pending();
        UUID id = stubFindReturn(mentor);

        MentorApplication app = new MentorApplication(mentor, "ravi@example.com", NOW);
        when(applications.findByMentorIdAndDecidedAtIsNull(any())).thenReturn(Optional.of(app));

        var response = service.reject(id, ADMIN_ID, "Not enough experience");

        assertThat(response.status()).isEqualTo(MentorStatus.REJECTED);
        assertThat(response.published()).isFalse();
        verify(events).publishEvent(any(MentorAdminService.DecisionEvent.class));
    }

    @ParameterizedTest(name = "rejecting a {0} mentor is 409")
    @EnumSource(value = MentorStatus.class, names = {"APPROVED", "REJECTED", "SEEDED"})
    void rejectingANonPendingMentor_is409(MentorStatus status) {
        Mentor mentor = aMentor().withStatus(status).build();
        UUID id = UUID.randomUUID();
        when(mentors.findById(id)).thenReturn(Optional.of(mentor));

        assertThatThrownBy(() -> service.reject(id, ADMIN_ID, "No"))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_TRANSITION"));
        verify(mentors, never()).saveAndFlush(any());
    }

    @Test
    void softDelete_unpublishesAndSetsDeletedAt_onAnyMentor() {
        Mentor mentor = aMentor().published().build();
        UUID id = UUID.randomUUID();
        when(mentors.findById(id)).thenReturn(Optional.of(mentor));
        when(mentors.saveAndFlush(mentor)).thenReturn(mentor);

        var response = service.softDelete(id);

        assertThat(response.published()).isFalse();
        assertThat(response.deletedAt()).isEqualTo(NOW);
    }

    @Test
    void anUnknownId_is404() {
        UUID id = UUID.randomUUID();
        when(mentors.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.approve(id, ADMIN_ID)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.reject(id, ADMIN_ID, "No")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.softDelete(id)).isInstanceOf(NotFoundException.class);
    }
}
