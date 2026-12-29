package com.thub.outpost.challenge.entity;

import com.thub.outpost.common.Auditable;
import com.thub.outpost.lookup.entity.Sector;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A problem a corporate wants founders to solve (spec p.4 Corporate Challenges).
 *
 * <ul>
 *   <li><b>Card fields</b> (always present): corporate, title, sector, theme, deadline, apply link.</li>
 *   <li><b>Detail section</b> (optional): problem statement, what the corporate is looking for, eligibility,
 *       timeline, offer type. {@link #hasDetail()} is true exactly when the problem statement has text, and it is
 *       maintained here, in {@link #setProblemStatement}, so it can never disagree with the statement. The table's
 *       CHECK constraint refuses a row where it does.</li>
 *   <li><b>New challenges are OPEN drafts</b> (published = false, status OPEN).</li>
 * </ul>
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "corporate_challenge")
public class Challenge extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "corporate_name", nullable = false)
    private String corporateName;

    @Column(name = "corporate_logo_url")
    private String corporateLogoUrl;

    @Column(nullable = false)
    private String title;

    // Many challenges share one sector. LAZY: the sector row loads only when something reads it.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sector_id", nullable = false)
    private Sector sector;

    @Column(nullable = false)
    private String theme;

    @Column(nullable = false)
    private LocalDate deadline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChallengeStatus status = ChallengeStatus.OPEN;

    @Column(name = "apply_url", nullable = false)
    private String applyUrl;

    @Column(nullable = false)
    private boolean published = false;

    /** Derived from problemStatement; only {@link #setProblemStatement} writes it. */
    @Column(name = "has_detail", nullable = false)
    private boolean hasDetail = false;

    @Column(name = "problem_statement")
    private String problemStatement;

    @Column(name = "looking_for")
    private String lookingFor;

    private String eligibility;

    private String timeline;

    @Enumerated(EnumType.STRING)
    @Column(name = "offer_type")
    private OfferType offerType;

    protected Challenge() {
        // required by JPA
    }

    /** Only the fields that must always have a value. Optional ones are set with the setters below. */
    public Challenge(String corporateName, String title, Sector sector, String theme, LocalDate deadline,
            String applyUrl) {
        this.corporateName = corporateName;
        this.title = title;
        this.sector = sector;
        this.theme = theme;
        this.deadline = deadline;
        this.applyUrl = applyUrl;
    }

    public UUID getId() {
        return id;
    }

    public String getCorporateName() {
        return corporateName;
    }

    public void setCorporateName(String corporateName) {
        this.corporateName = corporateName;
    }

    public String getCorporateLogoUrl() {
        return corporateLogoUrl;
    }

    public void setCorporateLogoUrl(String corporateLogoUrl) {
        this.corporateLogoUrl = corporateLogoUrl;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Sector getSector() {
        return sector;
    }

    public void setSector(Sector sector) {
        this.sector = sector;
    }

    public String getTheme() {
        return theme;
    }

    public void setTheme(String theme) {
        this.theme = theme;
    }

    public LocalDate getDeadline() {
        return deadline;
    }

    public void setDeadline(LocalDate deadline) {
        this.deadline = deadline;
    }

    public ChallengeStatus getStatus() {
        return status;
    }

    public void setStatus(ChallengeStatus status) {
        this.status = status;
    }

    public String getApplyUrl() {
        return applyUrl;
    }

    public void setApplyUrl(String applyUrl) {
        this.applyUrl = applyUrl;
    }

    public boolean isPublished() {
        return published;
    }

    public void setPublished(boolean published) {
        this.published = published;
    }

    /** True exactly when the problem statement has text. There is no setter: it follows the statement. */
    public boolean hasDetail() {
        return hasDetail;
    }

    public String getProblemStatement() {
        return problemStatement;
    }

    /** A blank statement is stored as null (no detail), and hasDetail follows it. */
    public void setProblemStatement(String problemStatement) {
        this.problemStatement = problemStatement == null || problemStatement.isBlank() ? null : problemStatement;
        this.hasDetail = this.problemStatement != null;
    }

    public String getLookingFor() {
        return lookingFor;
    }

    public void setLookingFor(String lookingFor) {
        this.lookingFor = lookingFor;
    }

    public String getEligibility() {
        return eligibility;
    }

    public void setEligibility(String eligibility) {
        this.eligibility = eligibility;
    }

    public String getTimeline() {
        return timeline;
    }

    public void setTimeline(String timeline) {
        this.timeline = timeline;
    }

    public OfferType getOfferType() {
        return offerType;
    }

    public void setOfferType(OfferType offerType) {
        this.offerType = offerType;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Challenge other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Challenge.class.hashCode();
    }
}
