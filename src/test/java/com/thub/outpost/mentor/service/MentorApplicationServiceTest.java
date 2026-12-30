package com.thub.outpost.mentor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.mentor.dto.MentorApplicationRequest;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorApplication;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorApplicationRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** The rules in MentorApplicationService, with no Spring and no database. */
@ExtendWith(MockitoExtension.class)
class MentorApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");

    @Mock
    MentorRepository mentors;
    @Mock
    MentorApplicationRepository applications;
    @Mock
    ExpertiseTagRepository tags;

    MentorApplicationService service;

    @BeforeEach
    void setUp() {
        service = new MentorApplicationService(mentors, applications, tags, Clock.fixed(NOW, ZoneId.of("Asia/Kolkata")));
    }

    private MentorApplicationRequest request(String email, List<String> expertise, String linkedin) {
        return new MentorApplicationRequest("  Asha Rao ", email, " CTO at Acme ", " Built startups ", expertise,
                "https://cal.com/asha", "  ", linkedin);
    }

    private void tagsExist() {
        when(tags.findByNameIgnoreCase(anyString())).thenAnswer(call -> Optional.of(new ExpertiseTag(call.getArgument(0))));
    }

    @Test
    void apply_createsAPendingUnpublishedMentor_andAnApplicationWithANormalizedEmail() {
        tagsExist();

        service.apply(request("  Asha@Example.COM ", List.of("Pricing"), "https://www.linkedin.com/in/asha"));

        ArgumentCaptor<Mentor> mentor = ArgumentCaptor.forClass(Mentor.class);
        verify(mentors).saveAndFlush(mentor.capture());
        assertThat(mentor.getValue().getStatus()).isEqualTo(MentorStatus.PENDING);
        assertThat(mentor.getValue().isPublished()).isFalse();
        assertThat(mentor.getValue().getName()).isEqualTo("Asha Rao");
        assertThat(mentor.getValue().getHeadline()).isEqualTo("CTO at Acme");
        assertThat(mentor.getValue().getBio()).isEqualTo("Built startups");
        assertThat(mentor.getValue().getPhotoUrl()).isNull(); // blank counts as not given
        assertThat(mentor.getValue().getLinks()).extracting(l -> l.label()).containsExactly("LinkedIn");
        ArgumentCaptor<MentorApplication> application = ArgumentCaptor.forClass(MentorApplication.class);
        verify(applications).saveAndFlush(application.capture());
        assertThat(application.getValue().getEmail()).isEqualTo("asha@example.com");
        assertThat(application.getValue().getSubmittedAt()).isEqualTo(NOW);
        assertThat(application.getValue().getDecidedAt()).isNull();
    }

    @Test
    void apply_withoutALinkedinUrl_storesNoLinks() {
        tagsExist();

        service.apply(request("a@example.com", List.of("Pricing"), null));

        ArgumentCaptor<Mentor> mentor = ArgumentCaptor.forClass(Mentor.class);
        verify(mentors).saveAndFlush(mentor.capture());
        assertThat(mentor.getValue().getLinks()).isEmpty();
    }

    @Test
    void apply_whenTheEmailAlreadyHasAnOpenApplication_is409_andSavesNothing() {
        when(applications.existsByEmailAndDecidedAtIsNull("asha@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.apply(request("Asha@Example.com", List.of("Pricing"), null)))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("APPLICATION_ALREADY_PENDING"));
        verify(mentors, never()).saveAndFlush(any());
        verify(tags, never()).insertIfAbsent(anyString());
    }

    @Test
    void apply_whenTwoSubmissionsRace_theDatabaseRefusalIsAlso409() {
        tagsExist();
        when(applications.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("one_open_per_email"));

        assertThatThrownBy(() -> service.apply(request("a@example.com", List.of("Pricing"), null)))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("APPLICATION_ALREADY_PENDING"));
    }

    @Test
    void topics_areTrimmed_spacesCollapsed_andRepeatsIgnoringCaseAreDropped() {
        tagsExist();

        service.apply(request("a@example.com", List.of("  Go   to   market ", "go to MARKET", "Pricing", "pricing"), null));

        verify(tags).insertIfAbsent("Go to market"); // the first spelling wins
        verify(tags).insertIfAbsent("Pricing");
        verify(tags, times(2)).insertIfAbsent(anyString());
        ArgumentCaptor<Mentor> mentor = ArgumentCaptor.forClass(Mentor.class);
        verify(mentors).saveAndFlush(mentor.capture());
        assertThat(mentor.getValue().getExpertise()).hasSize(2);
    }
}
