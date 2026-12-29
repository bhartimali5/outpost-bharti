package com.thub.outpost.offer.entity;

import com.thub.outpost.common.Auditable;
import com.thub.outpost.partner.entity.Partner;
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
 * One benefit a partner gives founders (spec p.7). New offers are drafts (published = false).
 *
 * <b>No shared Publishable base class (OP-029 asked to decide).</b> Grant and Offer both have publish() and
 * unpublish(), but they are two lines each, and the two entities differ where it counts: a Grant also has an
 * expired flag and a derived status, an Offer expires through valid_until. A base class would share almost nothing
 * and tie the two together. With challenges (OP-031) and mentors there will be four copies: revisit then.
 *
 * equals/hashCode follow the same id-based pattern as Grant (no Lombok @Data on entities).
 */
@Entity
@Table(name = "offer")
public class Offer extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Many offers belong to one partner. LAZY: the partner row loads only when something reads it.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "partner_id", nullable = false)
    private Partner partner;

    @Column(nullable = false)
    private String headline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OfferCategory category;

    @Column(name = "eligibility_note")
    private String eligibilityNote;

    @Column(name = "what_you_get", nullable = false)
    private String whatYouGet;

    @Column(name = "how_to_claim", nullable = false)
    private String howToClaim;

    @Column(name = "claim_url")
    private String claimUrl;

    @Column(name = "claim_code")
    private String claimCode;

    /** null means the offer does not expire. */
    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(nullable = false)
    private boolean published = false;

    protected Offer() {
        // required by JPA
    }

    public Offer(Partner partner, String headline, OfferCategory category, String whatYouGet, String howToClaim) {
        this.partner = partner;
        this.headline = headline;
        this.category = category;
        this.whatYouGet = whatYouGet;
        this.howToClaim = howToClaim;
    }

    /** Overwrites every content field (PUT). Whether the offer is published changes only through publish/unpublish. */
    public void update(Partner partner, String headline, OfferCategory category, String eligibilityNote,
            String whatYouGet, String howToClaim, String claimUrl, String claimCode, LocalDate validUntil) {
        this.partner = partner;
        this.headline = headline;
        this.category = category;
        this.eligibilityNote = eligibilityNote;
        this.whatYouGet = whatYouGet;
        this.howToClaim = howToClaim;
        this.claimUrl = claimUrl;
        this.claimCode = claimCode;
        this.validUntil = validUntil;
    }

    public UUID getId() {
        return id;
    }

    public Partner getPartner() {
        return partner;
    }

    public String getHeadline() {
        return headline;
    }

    public OfferCategory getCategory() {
        return category;
    }

    public String getEligibilityNote() {
        return eligibilityNote;
    }

    public String getWhatYouGet() {
        return whatYouGet;
    }

    public String getHowToClaim() {
        return howToClaim;
    }

    public String getClaimUrl() {
        return claimUrl;
    }

    public String getClaimCode() {
        return claimCode;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public boolean isPublished() {
        return published;
    }

    public void publish() {
        this.published = true;
    }

    public void unpublish() {
        this.published = false;
    }

    /** An offer is valid through its valid_until day; with no date it never expires. */
    public boolean isExpiredOn(LocalDate today) {
        return validUntil != null && validUntil.isBefore(today);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Offer other && getId() != null && getId().equals(other.getId());
    }

    @Override
    public int hashCode() {
        return Offer.class.hashCode();
    }
}
