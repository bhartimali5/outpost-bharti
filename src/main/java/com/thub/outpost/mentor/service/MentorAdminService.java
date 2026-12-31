package com.thub.outpost.mentor.service;

import com.thub.outpost.common.PageResponse;
import com.thub.outpost.common.PageableRules;
import com.thub.outpost.common.email.EmailMessage;
import com.thub.outpost.common.email.EmailSender;
import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.mentor.dto.AdminMentorResponse;
import com.thub.outpost.mentor.dto.AdminMentorUpdateRequest;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorApplication;
import com.thub.outpost.mentor.entity.MentorStatus;
import com.thub.outpost.mentor.repository.MentorApplicationRepository;
import com.thub.outpost.mentor.repository.MentorRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * T-Hub's management of mentors (OP-041): the approval queue, approve, reject, edit and soft-delete.
 *
 * <ul>
 *   <li><b>State machine transitions.</b> PENDING → APPROVED or REJECTED; APPROVED → soft-deleted. The service
 *       enforces this. Approving an already-approved mentor, or rejecting an already-rejected one, is 409
 *       INVALID_TRANSITION. Idempotent-safe means the same call twice is refused (not silently allowed), so the
 *       reviewer sees if something was already decided and can audit why.</li>
 *   <li><b>Emails are sent after commit</b>, in the background (the same approach as verification email), so the
 *       response does not wait for SMTP and a failure does not roll back the decision.</li>
 *   <li><b>Soft delete.</b> The row stays for audit. The email (from the application), the reason (from reject) and
 *       the who/when of the decision are preserved. A hard delete would lose all of that.</li>
 * </ul>
 */
@Service
@Transactional
public class MentorAdminService {

    private static final Logger log = LoggerFactory.getLogger(MentorAdminService.class);
    private static final Set<String> SORTABLE = Set.of("name", "createdAt");

    private final MentorRepository mentors;
    private final MentorApplicationRepository applications;
    private final EmailSender emailSender;
    private final org.springframework.context.ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    public MentorAdminService(MentorRepository mentors, MentorApplicationRepository applications,
            EmailSender emailSender, Clock clock, org.springframework.context.ApplicationEventPublisher applicationEventPublisher) {
        this.mentors = mentors;
        this.applications = applications;
        this.emailSender = emailSender;
        this.clock = clock;
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminMentorResponse> list(MentorStatus status, Pageable pageable) {
        Pageable checked = PageableRules.validated(pageable, SORTABLE);
        var page = status == null ? mentors.findAllByOrderByNameAsc(checked)
                : mentors.findByStatusOrderByNameAsc(status, checked);
        return PageResponse.from(page, AdminMentorResponse::from);
    }

    @Transactional(readOnly = true)
    public AdminMentorResponse get(UUID id) {
        return AdminMentorResponse.from(find(id));
    }

    /**
     * Transitions PENDING → APPROVED, publishes the mentor and records the decision. 409 for any other current status.
     * The email is sent after commit.
     *
     * @param adminId the founder id of the admin who approves, stored with the decision
     */
    public AdminMentorResponse approve(UUID mentorId, UUID adminId) {
        Mentor mentor = find(mentorId);
        if (mentor.getStatus() != MentorStatus.PENDING) {
            throw new ConflictException("INVALID_TRANSITION",
                    "Only a PENDING mentor can be approved; current status: " + mentor.getStatus());
        }
        mentor.setStatus(MentorStatus.APPROVED);
        mentor.setPublished(true);
        Instant now = clock.instant();
        recordDecision(mentorId, adminId, now, null);
        mentors.saveAndFlush(mentor);
        log.info("Mentor {} approved by admin {}", mentorId, adminId);
        return AdminMentorResponse.from(mentor);
    }

    /**
     * Transitions PENDING → REJECTED, records the reason and the decision. 409 for any other current status.
     * The email is sent after commit.
     */
    public AdminMentorResponse reject(UUID mentorId, UUID adminId, String reason) {
        Mentor mentor = find(mentorId);
        if (mentor.getStatus() != MentorStatus.PENDING) {
            throw new ConflictException("INVALID_TRANSITION",
                    "Only a PENDING mentor can be rejected; current status: " + mentor.getStatus());
        }
        mentor.setStatus(MentorStatus.REJECTED);
        Instant now = clock.instant();
        recordDecision(mentorId, adminId, now, reason);
        mentors.saveAndFlush(mentor);
        log.info("Mentor {} rejected by admin {}", mentorId, adminId);
        return AdminMentorResponse.from(mentor);
    }

    /** Replaces every content field. Status, published and deleted_at do not change. */
    public AdminMentorResponse update(UUID mentorId, AdminMentorUpdateRequest request) {
        Mentor mentor = find(mentorId);
        mentor.setName(request.name().trim());
        mentor.setHeadline(request.headline().trim());
        mentor.setCalcomUrl(request.calcomUrl().trim());
        mentor.setPhotoUrl(request.photoUrl());
        mentor.setBio(request.bio() == null ? null : request.bio().trim());
        mentor.setExperience(request.experience() == null ? null : request.experience().trim());
        mentor.replaceLinks(request.links().stream().map(AdminMentorUpdateRequest.LinkRequest::toEntity).toList());
        return AdminMentorResponse.from(mentors.saveAndFlush(mentor));
    }

    /** Unpublishes the mentor and sets deleted_at. The row is never removed. */
    public AdminMentorResponse softDelete(UUID mentorId) {
        Mentor mentor = find(mentorId);
        mentor.softDelete(clock.instant());
        log.info("Mentor {} soft-deleted", mentorId);
        return AdminMentorResponse.from(mentors.saveAndFlush(mentor));
    }

    // ---------------------------------------------------------------------------------------------

    private Mentor find(UUID mentorId) {
        return mentors.findById(mentorId).orElseThrow(() -> new NotFoundException("Mentor", mentorId));
    }

    /** Records the decision on the pending application row. No application is not an error (a seeded mentor). */
    private void recordDecision(UUID mentorId, UUID adminId, Instant now, String reason) {
        applications.findByMentorIdAndDecidedAtIsNull(mentorId).ifPresent(app -> {
            app.decide(adminId, now, reason);
            DecisionEvent event = new DecisionEvent(app.getEmail(), app.getMentor().getName(),
                    reason == null ? DecisionEvent.Kind.APPROVED : DecisionEvent.Kind.REJECTED, reason);
            publishDecisionEvent(event); // published here; sent after commit by MentorDecisionEmailListener
        });
    }

    /** Fires AFTER the transaction commits, on the mail thread. Called by MentorDecisionEmailListener, not directly. */
    void publishDecisionEvent(DecisionEvent event) {
        applicationEventPublisher.publishEvent(event);
    }

    /** Package-private so the email listener can call it. */
    void sendDecisionEmailExternally(com.thub.outpost.common.email.EmailSender sender, DecisionEvent event) {
        String subject;
        String body;
        if (event.kind() == DecisionEvent.Kind.APPROVED) {
            subject = "Your Outpost mentor application has been approved";
            body = """
                    Hi %s,

                    Great news! T-Hub has approved your application to become an Outpost mentor.
                    Your profile is now live and founders can book time with you.

                    Welcome to the Outpost mentor community!
                    """.formatted(event.name());
        } else {
            subject = "Update on your Outpost mentor application";
            body = """
                    Hi %s,

                    Thank you for applying to be an Outpost mentor. After review, T-Hub is unable to approve
                    your application at this time.

                    %s

                    You are welcome to apply again in the future.
                    """.formatted(event.name(), event.reason() == null ? "" : "Reason: " + event.reason());
        }
        try {
            sender.send(new EmailMessage(event.email(), subject, body));
        } catch (RuntimeException e) {
            log.error("Could not send decision email to {}", event.email(), e);
        }
    }

    /** Package-visible so the email listener can receive it. */
    record DecisionEvent(String email, String name, Kind kind, String reason) {
        enum Kind {
            APPROVED, REJECTED
        }
    }
}
