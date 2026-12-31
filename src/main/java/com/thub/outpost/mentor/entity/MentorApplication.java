package com.thub.outpost.mentor.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * The private side of a mentor application (OP-040): the applicant's email and, from OP-041, the decision. What
 * founders will see after approval lives on the {@link Mentor} row; the email never leaves this table.
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "mentor_application")
public class MentorApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mentor_id", nullable = false)
    private Mentor mentor;

    /** Trimmed and lower-case: the table refuses anything else. */
    @Column(nullable = false)
    private String email;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    private String reason;

    protected MentorApplication() {
        // required by JPA
    }

    public MentorApplication(Mentor mentor, String email, Instant submittedAt) {
        this.mentor = mentor;
        this.email = email;
        this.submittedAt = submittedAt;
    }

    public UUID getId() {
        return id;
    }

    public Mentor getMentor() {
        return mentor;
    }

    public String getEmail() {
        return email;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public String getReason() {
        return reason;
    }

    public void decide(UUID byFounderId, Instant at, String rejectionReason) {
        this.decidedBy = byFounderId;
        this.decidedAt = at;
        this.reason = rejectionReason;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof MentorApplication other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return MentorApplication.class.hashCode();
    }
}
