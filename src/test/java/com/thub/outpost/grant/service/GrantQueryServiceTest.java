package com.thub.outpost.grant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.grant.dto.GrantCardResponse;
import com.thub.outpost.grant.dto.GrantDetailResponse;
import com.thub.outpost.grant.dto.GrantFilter;
import com.thub.outpost.grant.entity.Grant;
import com.thub.outpost.grant.entity.GrantType;
import com.thub.outpost.grant.entity.IssuingBodyType;
import com.thub.outpost.grant.repository.GrantRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests of the founder query service. What each Specification selects is proven against a real
 * Postgres in GrantSpecificationsIT; here we check the service's own decisions.
 */
@ExtendWith(MockitoExtension.class)
class GrantQueryServiceTest {

    private static final GrantFilter NO_FILTERS = new GrantFilter(null, null, null, null, null, null, null, null);

    @Mock
    GrantRepository grants;

    GrantQueryService service;

    @BeforeEach
    void setUp() {
        service = new GrantQueryService(grants, Clock.fixed(Instant.parse("2026-06-15T06:00:00Z"), ZoneId.of("Asia/Kolkata")));
    }

    @Test
    void get_returnsTheDetailOfAPublishedGrant() {
        Grant grant = grant("Seed Fund");
        when(grants.findByIdAndPublishedTrue(grant.getId())).thenReturn(Optional.of(grant));

        GrantDetailResponse detail = service.get(grant.getId());

        assertThat(detail.id()).isEqualTo(grant.getId());
        assertThat(detail.name()).isEqualTo("Seed Fund");
    }

    @Test
    void get_onlyEverAsksForPublishedGrants_soADraftIsNotFound() {
        UUID id = UUID.randomUUID();
        when(grants.findByIdAndPublishedTrue(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id))
                .isInstanceOfSatisfying(NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("GRANT_NOT_FOUND"));
        // The plain findById, which would also return drafts, is never used.
        verify(grants, org.mockito.Mockito.never()).findById(any());
    }

    @Test
    void list_mapsEachGrantToACard_andKeepsThePagingNumbers() {
        Pageable page = PageRequest.of(1, 2, Sort.by("name"));
        when(grants.findAll(any(Specification.class), eq(page)))
                .thenReturn(new PageImpl<>(List.of(grant("A"), grant("B")), page, 5));

        PageResponse<GrantCardResponse> response = service.list(NO_FILTERS, page);

        assertThat(response.content()).extracting(GrantCardResponse::name).containsExactly("A", "B");
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    void list_rejectsBadPagingBeforeTouchingTheDatabase() {
        assertThatThrownBy(() -> service.list(NO_FILTERS, PageRequest.of(0, 51))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.list(NO_FILTERS, PageRequest.of(0, 20, Sort.by("stages.name"))))
                .isInstanceOf(ValidationException.class);
        verifyNoInteractions(grants);
    }

    private static Grant grant(String name) {
        Grant grant = new Grant(name, "DPIIT", IssuingBodyType.CENTRAL, GrantType.GRANT, "s", "https://example.org");
        ReflectionTestUtils.setField(grant, "id", UUID.randomUUID());
        grant.publish();
        return grant;
    }
}
