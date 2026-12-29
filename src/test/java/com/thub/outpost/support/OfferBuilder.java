package com.thub.outpost.support;

import com.thub.outpost.offer.entity.Offer;
import com.thub.outpost.offer.entity.OfferCategory;
import com.thub.outpost.partner.entity.Partner;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Test Data Builder for {@link Offer}. The partner must be a SAVED partner (the offer table has a foreign key to it).
 * build() returns an unsaved entity, a draft unless published() is called.
 */
public final class OfferBuilder {

    private final Partner partner;
    private String headline = "Offer " + UUID.randomUUID();
    private OfferCategory category = OfferCategory.CLOUD;
    private LocalDate validUntil;
    private boolean published;

    private OfferBuilder(Partner partner) {
        this.partner = partner;
    }

    public static OfferBuilder anOffer(Partner partner) {
        return new OfferBuilder(partner);
    }

    public OfferBuilder withHeadline(String headline) {
        this.headline = headline;
        return this;
    }

    public OfferBuilder ofCategory(OfferCategory category) {
        this.category = category;
        return this;
    }

    public OfferBuilder validUntil(LocalDate validUntil) {
        this.validUntil = validUntil;
        return this;
    }

    public OfferBuilder published() {
        this.published = true;
        return this;
    }

    public Offer build() {
        Offer offer = new Offer(partner, headline, category, "Free credits", "Sign up with your T-Hub email");
        offer.update(partner, headline, category, null, "Free credits", "Sign up with your T-Hub email", null, null,
                validUntil);
        if (published) {
            offer.publish();
        }
        return offer;
    }
}
