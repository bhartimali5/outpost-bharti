package com.thub.outpost.challenge.service;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.challenge.dto.ChallengeFilter;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.lookup.entity.Sector;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** The founder-side rules of ChallengeQueryService: sort keywords, paging checks and the published-only reads. */
@ExtendWith(MockitoExtension.class)
class ChallengeQueryServiceTest {

    private static final ChallengeFilter NO_FILTER = new ChallengeFilter(null, null, null, null, null);

    @Mock
    ChallengeRepository challenges;

    ChallengeQueryService service;
    Sector sector = new Sector("AgriTech", 1);

    @BeforeEach
    void setUp() {
        service = new ChallengeQueryService(challenges);
    }

    @SuppressWarnings("unchecked")
    private Pageable listedWith(String sort, int page, int size) {
        when(challenges.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
        service.list(NO_FILTER, sort, page, size);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(challenges).findAll(any(Specification.class), pageable.capture());
        return pageable.getValue();
    }

    @Test
    void noSort_orBlank_orNewest_meansNewestFirst_withTheIdAsAStableTieBreak() {
        Sort expected = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

        assertThat(listedWith(null, 0, 20).getSort()).isEqualTo(expected);
    }

    @Test
    void blankSort_isTheDefaultToo() {
        assertThat(listedWith("  ", 0, 20).getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
    }

    @Test
    void sortDeadline_isSoonestFirst_thenNewest_thenId() {
        assertThat(listedWith("deadline", 0, 20).getSort())
                .isEqualTo(Sort.by(Sort.Order.asc("deadline"), Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "createdAt", "createdAt,desc", "NEWEST", "Deadline", "deadline,asc", "-deadline"})
    void anyOtherSort_is400_onTheSortField_andNothingIsQueried(String sort) {
        assertThatThrownBy(() -> service.list(NO_FILTER, sort, 0, 20)).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("sort"));
        verify(challenges, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    void thePageAndSizeAreHandedOn_andBadOnesAre400() {
        Pageable pageable = listedWith("newest", 3, 7);

        assertThat(pageable.getPageNumber()).isEqualTo(3);
        assertThat(pageable.getPageSize()).isEqualTo(7);
        assertThatThrownBy(() -> service.list(NO_FILTER, "newest", -1, 20)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.list(NO_FILTER, "newest", 0, 51)).isInstanceOf(ValidationException.class);
    }

    @Test
    void list_mapsEachChallengeToACard_includingAClosedOne() {
        Challenge closed = aChallenge(sector).titled("Closed one").closed().published().build();
        when(challenges.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(closed)));

        var page = service.list(NO_FILTER, null, 0, 20);

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).status()).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(page.content().get(0).title()).isEqualTo("Closed one");
    }

    @Test
    void get_andApplyLink_readOnlyPublishedChallenges_andAnythingElseIs404() {
        UUID id = UUID.randomUUID();
        when(challenges.findByIdAndPublishedTrue(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.applyLink(id)).isInstanceOf(NotFoundException.class);
        verify(challenges, never()).findById(any());
    }

    @Test
    void applyLink_isTheUrlAndTheStatus_forAnOpenAndAClosedChallenge() {
        Challenge open = aChallenge(sector).withApplyUrl("https://a.example/apply").published().build();
        Challenge closed = aChallenge(sector).withApplyUrl("https://b.example/apply").published().closed().build();
        UUID openId = UUID.randomUUID();
        UUID closedId = UUID.randomUUID();
        when(challenges.findByIdAndPublishedTrue(openId)).thenReturn(Optional.of(open));
        when(challenges.findByIdAndPublishedTrue(closedId)).thenReturn(Optional.of(closed));

        assertThat(service.applyLink(openId).applyUrl()).isEqualTo("https://a.example/apply");
        assertThat(service.applyLink(openId).status()).isEqualTo(ChallengeStatus.OPEN);
        assertThat(service.applyLink(closedId).status()).isEqualTo(ChallengeStatus.CLOSED);
    }

    @Test
    void themes_comeStraightFromTheRepository() {
        when(challenges.findPublishedThemes()).thenReturn(List.of("Payments", "Sustainability"));

        assertThat(service.themes()).containsExactly("Payments", "Sustainability");
    }
}
