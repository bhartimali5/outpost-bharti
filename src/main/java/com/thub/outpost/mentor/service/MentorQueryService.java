package com.thub.outpost.mentor.service;

import com.thub.outpost.common.ListingSupport;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.mentor.dto.MentorCardResponse;
import com.thub.outpost.mentor.dto.MentorDetailResponse;
import com.thub.outpost.mentor.dto.MentorFilter;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.mentor.repository.MentorSpecifications;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The founder side of mentors: read-only queries over the mentors T-Hub has approved and published.
 *
 * A page of mentors costs two SELECTs: the page itself (the tag names of each mentor come in the same statement, see
 * {@link Mentor#getExpertiseNames()}) and the count for the total. No query per mentor.
 */
@Service
@Transactional(readOnly = true)
public class MentorQueryService {

    /** Alphabetical by name; the id is the tie-break so paging never repeats or skips a card. */
    private static final Sort ORDER = Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id"));

    private final MentorRepository mentors;

    public MentorQueryService(MentorRepository mentors) {
        this.mentors = mentors;
    }

    public PageResponse<MentorCardResponse> list(MentorFilter filter, int page, int size) {
        Page<Mentor> result = mentors.findAll(MentorSpecifications.forFilter(filter),
                ListingSupport.pageRequest(page, size, ORDER));
        return PageResponse.from(result, MentorCardResponse::from);
    }

    /**
     * One approved, published mentor. Anyone else (pending, rejected, unpublished, or an id that does not exist) gets
     * the same 404 MENTOR_NOT_FOUND, so the API does not reveal that an application is waiting.
     */
    public MentorDetailResponse get(UUID id) {
        return mentors.findByIdAndPublishedTrueAndStatus(id, MentorStatus.APPROVED)
                .map(MentorDetailResponse::from)
                .orElseThrow(() -> new NotFoundException("Mentor", id));
    }
}
