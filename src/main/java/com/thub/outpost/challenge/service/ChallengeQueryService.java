package com.thub.outpost.challenge.service;

import com.thub.outpost.challenge.dto.ApplyLinkResponse;
import com.thub.outpost.challenge.dto.ChallengeCardResponse;
import com.thub.outpost.challenge.dto.ChallengeDetailResponse;
import com.thub.outpost.challenge.dto.ChallengeFilter;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.challenge.repository.ChallengeSpecifications;
import com.thub.outpost.common.ListingSupport;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The founder side of challenges: read-only queries over what T-Hub has published. (The admin side, with writes, is
 * {@link ChallengeAdminService}.) Closed challenges are listed too, marked with their status.
 */
@Service
@Transactional(readOnly = true)
public class ChallengeQueryService {

    private final ChallengeRepository challenges;

    public ChallengeQueryService(ChallengeRepository challenges) {
        this.challenges = challenges;
    }

    /**
     * @param sort "newest" (newest first, the default) or "deadline" (soonest first); anything else is a 400
     */
    public PageResponse<ChallengeCardResponse> list(ChallengeFilter filter, String sort, int page, int size) {
        Page<Challenge> result = challenges.findAll(ChallengeSpecifications.forFilter(filter),
                ListingSupport.pageRequest(page, size, sortFor(sort)));
        return PageResponse.from(result, ChallengeCardResponse::from);
    }

    /**
     * One published challenge, open or closed. A draft gets exactly the same 404 as an id that does not exist
     * (CHALLENGE_NOT_FOUND), so the API does not reveal that an unpublished challenge is there.
     */
    public ChallengeDetailResponse get(UUID id) {
        return challenges.findByIdAndPublishedTrue(id)
                .map(ChallengeDetailResponse::from)
                .orElseThrow(() -> new NotFoundException("Challenge", id));
    }

    /**
     * The connect action: the apply link plus the status. It only READS: Outpost does not track who applies (spec p.4),
     * so nothing is recorded here, not even a counter.
     */
    public ApplyLinkResponse applyLink(UUID id) {
        return challenges.findByIdAndPublishedTrue(id)
                .map(c -> new ApplyLinkResponse(c.getApplyUrl(), c.getStatus()))
                .orElseThrow(() -> new NotFoundException("Challenge", id));
    }

    /** The distinct themes of published challenges, alphabetical. */
    public List<String> themes() {
        return challenges.findPublishedThemes();
    }

    /**
     * The id is the last sort key so that two challenges with the same creation time or deadline always come in the
     * same order: without it, paging could repeat or skip a card between pages.
     */
    private static Sort sortFor(String sort) {
        if (sort == null || sort.isBlank() || sort.equals("newest")) {
            return Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
        }
        if (sort.equals("deadline")) {
            return Sort.by(Sort.Order.asc("deadline"), Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
        }
        throw new ValidationException("INVALID_PAGE_REQUEST", "Invalid sorting parameter",
                List.of(new FieldIssue("sort", "must be newest or deadline")));
    }
}
