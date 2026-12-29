package com.thub.outpost.support;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.entity.OfferType;
import com.thub.outpost.lookup.entity.Sector;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Test Data Builder for {@link Challenge}. The sector must be a SAVED sector (the table has a foreign key to it).
 * build() returns an unsaved entity: an OPEN draft with no detail section, unless told otherwise.
 *
 * <pre>
 * Challenge c = aChallenge(sector).titled("Cut cold-chain losses").withDetail("Spoilage is 20%").published().build();
 * </pre>
 */
public final class ChallengeBuilder {

    private final Sector sector;
    private String corporateName = "Corporate " + UUID.randomUUID();
    private String title = "Challenge " + UUID.randomUUID();
    private String theme = "Sustainability";
    private LocalDate deadline = LocalDate.of(2099, 12, 31);
    private String applyUrl = "https://corporate.example/apply";
    private String logoUrl;
    private boolean published;
    private ChallengeStatus status = ChallengeStatus.OPEN;
    private String problemStatement;
    private String lookingFor;
    private String eligibility;
    private String timeline;
    private OfferType offerType;

    private ChallengeBuilder(Sector sector) {
        this.sector = sector;
    }

    public static ChallengeBuilder aChallenge(Sector sector) {
        return new ChallengeBuilder(sector);
    }

    public ChallengeBuilder byCorporate(String corporateName) {
        this.corporateName = corporateName;
        return this;
    }

    public ChallengeBuilder titled(String title) {
        this.title = title;
        return this;
    }

    public ChallengeBuilder onTheme(String theme) {
        this.theme = theme;
        return this;
    }

    public ChallengeBuilder withDeadline(LocalDate deadline) {
        this.deadline = deadline;
        return this;
    }

    public ChallengeBuilder withApplyUrl(String applyUrl) {
        this.applyUrl = applyUrl;
        return this;
    }

    public ChallengeBuilder withLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
        return this;
    }

    public ChallengeBuilder published() {
        this.published = true;
        return this;
    }

    public ChallengeBuilder closed() {
        this.status = ChallengeStatus.CLOSED;
        return this;
    }

    /** Adds the detail section: the statement plus a full set of the other detail fields. */
    public ChallengeBuilder withDetail(String problemStatement) {
        this.problemStatement = problemStatement;
        this.lookingFor = "A working prototype";
        this.eligibility = "Registered startups";
        this.timeline = "12 weeks";
        this.offerType = OfferType.PILOT;
        return this;
    }

    public Challenge build() {
        Challenge challenge = new Challenge(corporateName, title, sector, theme, deadline, applyUrl);
        challenge.setCorporateLogoUrl(logoUrl);
        challenge.setPublished(published);
        challenge.setStatus(status);
        challenge.setProblemStatement(problemStatement);
        challenge.setLookingFor(lookingFor);
        challenge.setEligibility(eligibility);
        challenge.setTimeline(timeline);
        challenge.setOfferType(offerType);
        return challenge;
    }
}
