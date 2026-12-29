package com.thub.outpost.offer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.offer.dto.OfferRequest;
import com.thub.outpost.offer.entity.Offer;
import com.thub.outpost.offer.entity.OfferCategory;
import com.thub.outpost.offer.repository.OfferRepository;
import com.thub.outpost.partner.entity.Partner;
import com.thub.outpost.partner.repository.PartnerRepository;
import com.thub.outpost.support.OfferBuilder;
import com.thub.outpost.support.PartnerBuilder;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** The rules in OfferAdminService, without Spring or a database. "Today" is fixed with a Clock. */
@ExtendWith(MockitoExtension.class)
class OfferAdminServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-03-15T06:00:00Z"), ZONE);

    @Mock
    OfferRepository offers;
    @Mock
    PartnerRepository partners;

    OfferAdminService service;
    Partner partner;

    @BeforeEach
    void setUp() {
        service = new OfferAdminService(offers, partners, CLOCK);
        partner = PartnerBuilder.aPartner().named("Acme").build();
        ReflectionTestUtils.setField(partner, "id", UUID.randomUUID());
    }

    private OfferRequest request(UUID partnerId, LocalDate validUntil) {
        return new OfferRequest(partnerId, " Credits ", OfferCategory.CLOUD, "  ", "Free credits", "Apply", null, " ",
                validUntil);
    }

    @Test
    void create_withAnUnknownPartner_is400_andSavesNothing() {
        UUID unknown = UUID.randomUUID();
        when(partners.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request(unknown, null))).isInstanceOf(ValidationException.class);
        verify(offers, never()).saveAndFlush(any());
    }

    @Test
    void create_trimsText_andTurnsBlankOptionalFieldsIntoNull_andSavesADraft() {
        when(partners.findById(partner.getId())).thenReturn(Optional.of(partner));
        when(offers.saveAndFlush(any(Offer.class))).thenAnswer(call -> call.getArgument(0));

        var response = service.create(request(partner.getId(), LocalDate.of(2027, 3, 14)));

        assertThat(response.headline()).isEqualTo("Credits");
        assertThat(response.eligibilityNote()).isNull();
        assertThat(response.claimCode()).isNull();
        assertThat(response.published()).isFalse();
        assertThat(response.expired()).isTrue(); // valid until yesterday (India date 2027-03-15)
    }

    @Test
    void anUnknownOfferId_is404() {
        UUID id = UUID.randomUUID();
        when(offers.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.publish(id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void publish_thenUnpublish_flipsTheFlag() {
        Offer offer = OfferBuilder.anOffer(partner).build();
        UUID id = UUID.randomUUID();
        when(offers.findById(id)).thenReturn(Optional.of(offer));
        when(offers.saveAndFlush(offer)).thenReturn(offer);

        assertThat(service.publish(id).published()).isTrue();
        assertThat(service.unpublish(id).published()).isFalse();
    }
}
