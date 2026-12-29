package com.thub.outpost.offer.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.thub.outpost.support.OfferBuilder;
import com.thub.outpost.support.PartnerBuilder;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** The expiry rule of an offer, with no Spring and no database. */
class OfferTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 15);

    private Offer offerValidUntil(LocalDate validUntil) {
        return OfferBuilder.anOffer(PartnerBuilder.aPartner().build()).validUntil(validUntil).build();
    }

    @Test
    void anOfferWithNoDate_neverExpires() {
        assertThat(offerValidUntil(null).isExpiredOn(TODAY)).isFalse();
        assertThat(offerValidUntil(null).isExpiredOn(TODAY.plusYears(50))).isFalse();
    }

    @Test
    void anOffer_isValidThroughItsLastDay_andExpiredTheDayAfter() {
        Offer offer = offerValidUntil(TODAY);

        assertThat(offer.isExpiredOn(TODAY.minusDays(1))).isFalse();
        assertThat(offer.isExpiredOn(TODAY)).isFalse(); // the last day still counts
        assertThat(offer.isExpiredOn(TODAY.plusDays(1))).isTrue();
    }

    @Test
    void publishAndUnpublish_flipTheFlag_andANewOfferIsADraft() {
        Offer offer = offerValidUntil(null);
        assertThat(offer.isPublished()).isFalse();

        offer.publish();
        assertThat(offer.isPublished()).isTrue();
        offer.unpublish();
        assertThat(offer.isPublished()).isFalse();
    }
}
