package com.thub.outpost.mentor.service;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.MentorRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The founder-side rules of MentorQueryService, with no Spring and no database. */
@ExtendWith(MockitoExtension.class)
class MentorQueryServiceTest {

    @Mock
    MentorRepository mentors;
    @InjectMocks
    MentorQueryService service;

    @Test
    void get_asksOnlyForPublishedApprovedMentors_andAnythingElseIs404() {
        UUID id = UUID.randomUUID();
        when(mentors.findByIdAndPublishedTrueAndStatus(id, MentorStatus.APPROVED)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
        verify(mentors, never()).findById(id); // never a lookup that could return a pending mentor
    }

    @Test
    void get_mapsTheCalcomUrlToBookingUrl_andKeepsTheLinkOrder() {
        Mentor mentor = aMentor().withCalcomUrl("https://cal.com/asha").withLink("A", "https://a.example")
                .withLink("B", "https://b.example").published().build();
        UUID id = UUID.randomUUID();
        when(mentors.findByIdAndPublishedTrueAndStatus(id, MentorStatus.APPROVED)).thenReturn(Optional.of(mentor));

        var response = service.get(id);

        assertThat(response.bookingUrl()).isEqualTo("https://cal.com/asha");
        assertThat(response.links()).extracting(l -> l.label()).containsExactly("A", "B");
        assertThat(response.expertise()).isEmpty();
    }
}
