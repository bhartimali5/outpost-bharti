package com.thub.outpost.mentor.entity;

import com.thub.outpost.common.Auditable;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A mentor founders can book time with (spec p.3 "Connect to People"). Booking itself happens on cal.com: Outpost only
 * stores the link ({@link #getCalcomUrl()}).
 *
 * <ul>
 *   <li><b>Expertise</b> is a many-to-many to {@link ExpertiseTag} through mentor_expertise.</li>
 *   <li><b>Links</b> (LinkedIn, website) are an ordered list stored in mentor_link.</li>
 *   <li><b>New mentors are PENDING and unpublished.</b> {@link #seeded} builds one that T-Hub loaded: APPROVED and
 *       published. The database refuses a published mentor that is not APPROVED.</li>
 * </ul>
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "mentor")
public class Mentor extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "photo_url")
    private String photoUrl;

    /** Role and company, for example "CTO at Acme". */
    @Column(nullable = false)
    private String headline;

    private String bio;

    private String experience;

    @Column(name = "calcom_url", nullable = false)
    private String calcomUrl;

    // Optional focus of the mentor. LAZY: the row loads only when something reads it.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stage_id")
    private Stage stage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sector_id")
    private Sector sector;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MentorStatus status = MentorStatus.PENDING;

    @Column(nullable = false)
    private boolean published = false;

    @Column(name = "deleted_at")
    private java.time.Instant deletedAt;

    // Set, not List: Hibernate removes from a Set with one DELETE; a List without an order column would delete and
    // re-insert every row of the join table.
    @ManyToMany
    @JoinTable(name = "mentor_expertise",
            joinColumns = @JoinColumn(name = "mentor_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id"))
    private Set<ExpertiseTag> expertise = new HashSet<>();

    /**
     * The tag names of this mentor, alphabetical, computed by the database INSIDE the query that loads the mentor
     * (a correlated sub-select). It is read-only and exists for the listing card: a page of 20 mentors needs their
     * tag names, and loading the real {@link #expertise} collection for them costs an extra query, while a fetch
     * join cannot be combined with paging. With this column a page is one SELECT (plus the count). It is NULL for a
     * mentor without tags; use {@link #getExpertiseNames()}. The detail page uses the real collection.
     */
    @Formula("(select array_agg(t.name order by t.name) from mentor_expertise me "
            + "join expertise_tag t on t.id = me.tag_id where me.mentor_id = id)")
    @JdbcTypeCode(SqlTypes.ARRAY)
    private String[] expertiseNames;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "mentor_link", joinColumns = @JoinColumn(name = "mentor_id"))
    @OrderColumn(name = "position")
    private List<MentorLink> links = new ArrayList<>();

    protected Mentor() {
        // required by JPA
    }

    /** Only the fields that must always have a value. A new mentor is PENDING and unpublished. */
    public Mentor(String name, String headline, String calcomUrl) {
        this.name = name;
        this.headline = headline;
        this.calcomUrl = calcomUrl;
    }

    /** A mentor from T-Hub's own list (OP-037): already approved, and visible to founders. */
    public static Mentor seeded(String name, String headline, String calcomUrl) {
        Mentor mentor = new Mentor(name, headline, calcomUrl);
        mentor.status = MentorStatus.APPROVED;
        mentor.published = true;
        return mentor;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhotoUrl() {
        return photoUrl;
    }

    public void setPhotoUrl(String photoUrl) {
        this.photoUrl = photoUrl;
    }

    public String getHeadline() {
        return headline;
    }

    public void setHeadline(String headline) {
        this.headline = headline;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getExperience() {
        return experience;
    }

    public void setExperience(String experience) {
        this.experience = experience;
    }

    public String getCalcomUrl() {
        return calcomUrl;
    }

    public void setCalcomUrl(String calcomUrl) {
        this.calcomUrl = calcomUrl;
    }

    public Stage getStage() {
        return stage;
    }

    public void setStage(Stage stage) {
        this.stage = stage;
    }

    public Sector getSector() {
        return sector;
    }

    public void setSector(Sector sector) {
        this.sector = sector;
    }

    public MentorStatus getStatus() {
        return status;
    }

    public void setStatus(MentorStatus status) {
        this.status = status;
    }

    public boolean isPublished() {
        return published;
    }

    public void setPublished(boolean published) {
        this.published = published;
    }

    public java.time.Instant getDeletedAt() {
        return deletedAt;
    }

    /** Soft-delete: the row is kept for audit but the mentor disappears from founders and can still be edited. */
    public void softDelete(java.time.Instant now) {
        this.published = false;
        this.deletedAt = now;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** Read-only view: change the tags with addExpertise and removeExpertise. */
    public Set<ExpertiseTag> getExpertise() {
        return java.util.Collections.unmodifiableSet(expertise);
    }

    /** The tag names, alphabetical, read with the mentor (see the field). Empty when there are no tags. */
    public List<String> getExpertiseNames() {
        return expertiseNames == null ? List.of() : List.of(expertiseNames);
    }

    public void addExpertise(ExpertiseTag tag) {
        expertise.add(tag);
    }

    public void removeExpertise(ExpertiseTag tag) {
        expertise.remove(tag);
    }

    /** Read-only view, in the order the links were given. Change it with replaceLinks. */
    public List<MentorLink> getLinks() {
        return java.util.Collections.unmodifiableList(links);
    }

    public void replaceLinks(List<MentorLink> newLinks) {
        links.clear();
        links.addAll(newLinks);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Mentor other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Mentor.class.hashCode();
    }
}
