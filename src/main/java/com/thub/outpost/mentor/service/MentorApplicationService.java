package com.thub.outpost.mentor.service;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.mentor.dto.MentorApplicationRequest;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorApplication;
import com.thub.outpost.mentor.entity.MentorLink;
import com.thub.outpost.mentor.repository.ExpertiseTagRepository;
import com.thub.outpost.mentor.repository.MentorApplicationRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A public mentor application (OP-040). It creates a mentor who is PENDING and unpublished, so founders cannot see the
 * applicant anywhere, plus the application row with the applicant's email. T-Hub decides in OP-041.
 *
 * <ul>
 *   <li><b>One open application per email</b>: 409 APPLICATION_ALREADY_PENDING. We check first for a clear answer, and
 *       the partial unique index on mentor_application decides when two submissions race.</li>
 *   <li><b>Topics become tags.</b> A topic that is not a tag yet is created, because no list of tags exists for the
 *       form to choose from. The cost is that an applicant can add tag names to the shared list. That is limited by
 *       the form's rate limit and the 5-topic cap, and a tag only shows to founders on an approved mentor. Rejected
 *       applicants' tags stay; cleaning unused tags is a later admin task.</li>
 * </ul>
 */
@Service
@Transactional
public class MentorApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MentorApplicationService.class);

    private final MentorRepository mentors;
    private final MentorApplicationRepository applications;
    private final ExpertiseTagRepository tags;
    private final Clock clock;

    public MentorApplicationService(MentorRepository mentors, MentorApplicationRepository applications,
            ExpertiseTagRepository tags, Clock clock) {
        this.mentors = mentors;
        this.applications = applications;
        this.tags = tags;
        this.clock = clock;
    }

    /** @throws ConflictException (409) APPLICATION_ALREADY_PENDING when this email already has an open application */
    public void apply(MentorApplicationRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (applications.existsByEmailAndDecidedAtIsNull(email)) {
            throw alreadyPending();
        }

        Mentor mentor = new Mentor(request.name().trim(), request.headline().trim(), request.calcomUrl().trim());
        mentor.setBio(request.bio().trim());
        mentor.setPhotoUrl(request.photoUrl());
        if (request.linkedinUrl() != null) {
            mentor.replaceLinks(List.of(new MentorLink("LinkedIn", request.linkedinUrl())));
        }
        resolveTags(request.expertise()).forEach(mentor::addExpertise);

        try {
            mentors.saveAndFlush(mentor);
            applications.saveAndFlush(new MentorApplication(mentor, email, clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw alreadyPending(); // the only constraint a valid request can break: one open application per email
        }
        log.info("Mentor application received for mentor {}", mentor.getId());
    }

    /** Trims, collapses inner spaces, drops repeats (ignoring case) and finds or creates each tag. */
    private List<ExpertiseTag> resolveTags(List<String> names) {
        Map<String, String> distinct = new LinkedHashMap<>();
        for (String raw : names) {
            String name = raw.trim().replaceAll("\\s+", " ");
            distinct.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        return distinct.values().stream().map(name -> {
            tags.insertIfAbsent(name);
            return tags.findByNameIgnoreCase(name).orElseThrow();
        }).toList();
    }

    private static ConflictException alreadyPending() {
        return new ConflictException("APPLICATION_ALREADY_PENDING",
                "An application for this email is already waiting for review");
    }
}
