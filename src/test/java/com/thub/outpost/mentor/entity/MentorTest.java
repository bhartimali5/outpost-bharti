package com.thub.outpost.mentor.entity;

import static com.thub.outpost.support.MentorBuilder.aMentor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The defaults and the small rules of the Mentor entity, with no Spring and no database. */
class MentorTest {

    @Test
    void aNewMentor_isPendingAndUnpublished_withNoTagsOrLinks() {
        Mentor mentor = new Mentor("Asha Rao", "CTO at Acme", "https://cal.com/asha");

        assertThat(mentor.getStatus()).isEqualTo(MentorStatus.PENDING);
        assertThat(mentor.isPublished()).isFalse();
        assertThat(mentor.getExpertise()).isEmpty();
        assertThat(mentor.getLinks()).isEmpty();
    }

    @Test
    void aSeededMentor_isApprovedAndPublished() {
        Mentor mentor = Mentor.seeded("Asha Rao", "CTO at Acme", "https://cal.com/asha");

        assertThat(mentor.getStatus()).isEqualTo(MentorStatus.APPROVED);
        assertThat(mentor.isPublished()).isTrue();
        assertThat(mentor.getName()).isEqualTo("Asha Rao");
        assertThat(mentor.getCalcomUrl()).isEqualTo("https://cal.com/asha");
    }

    @Test
    void tags_areASet_soAddingTheSameTagTwiceKeepsOne() {
        ExpertiseTag fundraising = new ExpertiseTag("Fundraising");
        Mentor mentor = aMentor().build();

        mentor.addExpertise(fundraising);
        mentor.addExpertise(fundraising);
        assertThat(mentor.getExpertise()).hasSize(1);

        mentor.removeExpertise(fundraising);
        assertThat(mentor.getExpertise()).isEmpty();
    }

    @Test
    void links_keepTheirOrder_andReplaceLinksReplacesTheWholeList() {
        Mentor mentor = aMentor().withLink("LinkedIn", "https://linkedin.example/asha")
                .withLink("Website", "https://asha.example").build();
        assertThat(mentor.getLinks()).extracting(MentorLink::label).containsExactly("LinkedIn", "Website");

        mentor.replaceLinks(List.of(new MentorLink("Blog", "https://blog.example")));

        assertThat(mentor.getLinks()).containsExactly(new MentorLink("Blog", "https://blog.example"));
    }

    @Test
    void theExposedCollections_cannotBeChangedFromOutside() {
        Mentor mentor = aMentor().withLink("LinkedIn", "https://linkedin.example/asha").build();

        assertThatThrownBy(() -> mentor.getLinks().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> mentor.getExpertise().add(new ExpertiseTag("x")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
