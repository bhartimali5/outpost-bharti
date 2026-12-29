package com.thub.outpost.support;

import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.mentor.entity.ExpertiseTag;
import com.thub.outpost.mentor.entity.Mentor;
import com.thub.outpost.mentor.entity.MentorLink;
import com.thub.outpost.mentor.entity.MentorStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Test Data Builder for {@link Mentor}. Tags, stage and sector must be SAVED rows (the tables have foreign keys).
 * build() returns an unsaved entity: a PENDING, unpublished mentor, unless approved() or published() is called.
 *
 * <pre>
 * Mentor m = aMentor().named("Asha Rao").withTags(fundraising, gtm).published().build();
 * </pre>
 */
public final class MentorBuilder {

    private String name = "Mentor " + UUID.randomUUID();
    private String headline = "CTO at Acme";
    private String calcomUrl = "https://cal.com/mentor";
    private String photoUrl;
    private String bio;
    private String experience;
    private Stage stage;
    private Sector sector;
    private MentorStatus status = MentorStatus.PENDING;
    private boolean published;
    private final List<ExpertiseTag> tags = new ArrayList<>();
    private final List<MentorLink> links = new ArrayList<>();

    private MentorBuilder() {
    }

    public static MentorBuilder aMentor() {
        return new MentorBuilder();
    }

    public MentorBuilder named(String name) {
        this.name = name;
        return this;
    }

    public MentorBuilder withHeadline(String headline) {
        this.headline = headline;
        return this;
    }

    public MentorBuilder withCalcomUrl(String calcomUrl) {
        this.calcomUrl = calcomUrl;
        return this;
    }

    public MentorBuilder withBio(String bio) {
        this.bio = bio;
        return this;
    }

    public MentorBuilder withExperience(String experience) {
        this.experience = experience;
        return this;
    }

    public MentorBuilder withPhoto(String photoUrl) {
        this.photoUrl = photoUrl;
        return this;
    }

    public MentorBuilder forStage(Stage stage) {
        this.stage = stage;
        return this;
    }

    public MentorBuilder forSector(Sector sector) {
        this.sector = sector;
        return this;
    }

    public MentorBuilder withTags(ExpertiseTag... tags) {
        this.tags.addAll(List.of(tags));
        return this;
    }

    public MentorBuilder withLink(String label, String url) {
        this.links.add(new MentorLink(label, url));
        return this;
    }

    public MentorBuilder approved() {
        this.status = MentorStatus.APPROVED;
        return this;
    }

    public MentorBuilder withStatus(MentorStatus status) {
        this.status = status;
        return this;
    }

    /** Published implies approved: the database refuses a published mentor that is not APPROVED. */
    public MentorBuilder published() {
        this.status = MentorStatus.APPROVED;
        this.published = true;
        return this;
    }

    public Mentor build() {
        Mentor mentor = new Mentor(name, headline, calcomUrl);
        mentor.setPhotoUrl(photoUrl);
        mentor.setBio(bio);
        mentor.setExperience(experience);
        mentor.setStage(stage);
        mentor.setSector(sector);
        mentor.setStatus(status);
        mentor.setPublished(published);
        tags.forEach(mentor::addExpertise);
        mentor.replaceLinks(links);
        return mentor;
    }
}
