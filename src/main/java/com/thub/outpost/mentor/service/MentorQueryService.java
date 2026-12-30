package com.thub.outpost.mentor.service;

import com.thub.outpost.common.ListingSupport;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.mentor.dto.MentorCardResponse;
import com.thub.outpost.mentor.dto.MentorFilter;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.repository.MentorRepository;
import com.thub.outpost.mentor.repository.MentorSpecifications;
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
}
