package com.thub.outpost.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class ListingSupportTest {

    @Test
    void containsPattern_lowerCasesTrimsAndWrapsInPercent() {
        assertThat(ListingSupport.containsPattern("  Cold Chain ")).isEqualTo("%cold chain%");
    }

    @Test
    void containsPattern_escapesTheLikeWildcardsAndTheEscapeCharacter() {
        assertThat(ListingSupport.containsPattern("100%")).isEqualTo("%100\\%%");
        assertThat(ListingSupport.containsPattern("a_b")).isEqualTo("%a\\_b%");
        assertThat(ListingSupport.containsPattern("a\\b")).isEqualTo("%a\\\\b%");
    }

    @Test
    void blankToNull_turnsBlankIntoNull_andTrimsTheRest() {
        assertThat(ListingSupport.blankToNull(null)).isNull();
        assertThat(ListingSupport.blankToNull("  ")).isNull();
        assertThat(ListingSupport.blankToNull(" x ")).isEqualTo("x");
    }

    @Test
    void pageRequest_acceptsTheLimits() {
        Pageable first = ListingSupport.pageRequest(0, 1, Sort.unsorted());
        Pageable last = ListingSupport.pageRequest(7, PageableRules.MAX_PAGE_SIZE, Sort.by("a"));

        assertThat(first.getPageSize()).isEqualTo(1);
        assertThat(last.getPageNumber()).isEqualTo(7);
        assertThat(last.getSort()).isEqualTo(Sort.by("a"));
    }

    @Test
    void pageRequest_listsEveryProblem_neverShrinksTheSize() {
        assertThatThrownBy(() -> ListingSupport.pageRequest(-1, 51, Sort.unsorted()))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getErrors())
                        .extracting(FieldIssue::field).containsExactlyInAnyOrder("page", "size"));
        assertThatThrownBy(() -> ListingSupport.pageRequest(0, 0, Sort.unsorted())).isInstanceOf(ValidationException.class);
    }
}
