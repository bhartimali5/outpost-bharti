package com.thub.outpost.challenge.service;

import com.thub.outpost.challenge.dto.ChallengeRequest;
import com.thub.outpost.challenge.dto.ChallengeResponse;
import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.challenge.repository.ChallengeSpecifications;
import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.PageableRules;
import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * T-Hub's management of corporate challenges (OP-031): create, edit, list, publish, unpublish, close, delete.
 *
 * <ul>
 *   <li>New challenges are OPEN drafts, as grants are drafts.</li>
 *   <li>"Today" is the business date in India ({@link Clock} is set to Asia/Kolkata), not the server's date: a
 *       deadline of "today" is still valid at 11 pm in India even when it is already tomorrow in UTC.</li>
 *   <li><b>Closing is final.</b> Closing (the close endpoint, or status CLOSED in an edit) cannot be undone: an edit
 *       that sets status OPEN on a CLOSED challenge is 409 CHALLENGE_CLOSED. Other edits to a closed challenge are
 *       still allowed (a typo in a title), and they never change its status.</li>
 *   <li>A deadline in the past is refused when it is NEW: on create, or when an edit changes the deadline. An edit
 *       that leaves the deadline as it is can still fix other fields after the deadline has passed.</li>
 * </ul>
 */
@Service
@Transactional
public class ChallengeAdminService {

    private static final Logger log = LoggerFactory.getLogger(ChallengeAdminService.class);

    /** Entity fields a client may sort the admin list by. */
    private static final Set<String> SORTABLE = Set.of("title", "corporateName", "deadline", "createdAt");

    private final ChallengeRepository challenges;
    private final SectorRepository sectors;
    private final Clock clock;

    public ChallengeAdminService(ChallengeRepository challenges, SectorRepository sectors, Clock clock) {
        this.challenges = challenges;
        this.sectors = sectors;
        this.clock = clock;
    }

    /** @throws ValidationException (400) with every problem found: sector, past deadline, half a detail section */
    public ChallengeResponse create(ChallengeRequest request) {
        List<FieldIssue> problems = new ArrayList<>();
        Sector sector = resolveSector(request, null, problems);
        requireNotInThePast(request.deadline(), problems);
        requireWholeDetail(request, problems);
        throwIfAny(problems);

        Challenge challenge = new Challenge(request.corporateName().trim(), request.title().trim(), sector,
                request.theme().trim(), request.deadline(), request.applyUrl());
        applyOptional(challenge, request);
        return ChallengeResponse.from(challenges.saveAndFlush(challenge));
    }

    @Transactional(readOnly = true)
    public ChallengeResponse get(UUID id) {
        return ChallengeResponse.from(find(id));
    }

    /** @param status optional filter; @param published optional filter; both null lists everything. */
    @Transactional(readOnly = true)
    public PageResponse<ChallengeResponse> list(ChallengeStatus status, Boolean published, Pageable pageable) {
        Specification<Challenge> filters = Specification.allOf(
                ChallengeSpecifications.hasStatus(status), ChallengeSpecifications.hasPublished(published));
        return PageResponse.from(challenges.findAll(filters, PageableRules.validated(pageable, SORTABLE)),
                ChallengeResponse::from);
    }

    /**
     * Full replace of the content fields (a field left out is cleared). Published is not touched. A deadline change
     * is allowed on an OPEN challenge.
     *
     * @throws ConflictException (409) CHALLENGE_CLOSED when the request would reopen a closed challenge
     */
    public ChallengeResponse update(UUID id, ChallengeRequest request) {
        Challenge challenge = find(id);
        if (challenge.getStatus() == ChallengeStatus.CLOSED && request.status() == ChallengeStatus.OPEN) {
            throw new ConflictException("CHALLENGE_CLOSED", "A closed challenge cannot be reopened");
        }
        List<FieldIssue> problems = new ArrayList<>();
        Sector sector = resolveSector(request, challenge.getSector(), problems);
        if (!request.deadline().equals(challenge.getDeadline())) {
            requireNotInThePast(request.deadline(), problems);
        }
        requireWholeDetail(request, problems);
        throwIfAny(problems);

        challenge.setCorporateName(request.corporateName().trim());
        challenge.setTitle(request.title().trim());
        challenge.setSector(sector);
        challenge.setTheme(request.theme().trim());
        challenge.setDeadline(request.deadline());
        challenge.setApplyUrl(request.applyUrl());
        applyOptional(challenge, request);
        if (request.status() == ChallengeStatus.CLOSED) {
            challenge.setStatus(ChallengeStatus.CLOSED); // closing through an edit; reopening was refused above
        }
        return ChallengeResponse.from(challenges.saveAndFlush(challenge));
    }

    public ChallengeResponse publish(UUID id) {
        Challenge challenge = find(id);
        challenge.setPublished(true);
        return ChallengeResponse.from(challenges.saveAndFlush(challenge));
    }

    public ChallengeResponse unpublish(UUID id) {
        Challenge challenge = find(id);
        challenge.setPublished(false);
        return ChallengeResponse.from(challenges.saveAndFlush(challenge));
    }

    /** Closes the challenge by hand. Closing a closed challenge changes nothing. */
    public ChallengeResponse close(UUID id) {
        Challenge challenge = find(id);
        challenge.setStatus(ChallengeStatus.CLOSED);
        log.info("Challenge {} closed by an admin", id);
        return ChallengeResponse.from(challenges.saveAndFlush(challenge));
    }

    public void delete(UUID id) {
        challenges.delete(find(id));
    }

    // ---------------------------------------------------------------------------------------------

    private Challenge find(UUID id) {
        return challenges.findById(id).orElseThrow(() -> new NotFoundException("Challenge", id));
    }

    /** The sector must exist and be active. An edit may keep the challenge's current sector even once deactivated. */
    private Sector resolveSector(ChallengeRequest request, Sector current, List<FieldIssue> problems) {
        if (current != null && current.getId().equals(request.sectorId())) {
            return current;
        }
        Sector sector = sectors.findById(request.sectorId()).filter(Sector::isActive).orElse(null);
        if (sector == null) {
            problems.add(new FieldIssue("sectorId", "unknown sector id: " + request.sectorId()));
        }
        return sector;
    }

    private void requireNotInThePast(LocalDate deadline, List<FieldIssue> problems) {
        if (deadline.isBefore(LocalDate.now(clock))) {
            problems.add(new FieldIssue("deadline", "must be today or a later date"));
        }
    }

    /** The detail section is all-or-nothing: the problem statement and what the corporate is looking for go together. */
    private static void requireWholeDetail(ChallengeRequest request, List<FieldIssue> problems) {
        if (request.problemStatement() != null && request.lookingFor() == null) {
            problems.add(new FieldIssue("lookingFor", "is required when problemStatement is given"));
        }
        if (request.lookingFor() != null && request.problemStatement() == null) {
            problems.add(new FieldIssue("problemStatement", "is required when lookingFor is given"));
        }
    }

    private static void throwIfAny(List<FieldIssue> problems) {
        if (!problems.isEmpty()) {
            throw new ValidationException("VALIDATION_FAILED", "Validation failed", problems);
        }
    }

    /** Copies the optional fields. setProblemStatement also keeps has_detail in step. */
    private static void applyOptional(Challenge challenge, ChallengeRequest request) {
        challenge.setCorporateLogoUrl(request.corporateLogoUrl());
        challenge.setProblemStatement(request.problemStatement());
        challenge.setLookingFor(request.lookingFor());
        challenge.setEligibility(request.eligibility());
        challenge.setTimeline(request.timeline());
        challenge.setOfferType(request.offerType());
    }
}
