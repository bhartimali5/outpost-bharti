package com.thub.outpost.partner.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.partner.dto.PartnerRequest;
import com.thub.outpost.partner.entity.Partner;
import com.thub.outpost.partner.repository.PartnerRepository;
import com.thub.outpost.support.PartnerBuilder;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** The rules in PartnerAdminService, without Spring or a database. */
@ExtendWith(MockitoExtension.class)
class PartnerAdminServiceTest {

    @Mock
    PartnerRepository partners;
    @InjectMocks
    PartnerAdminService service;

    private static PartnerRequest request(String name) {
        return new PartnerRequest(name, null, null, null);
    }

    @Test
    void create_withATakenName_isRefused_andNothingIsSaved() {
        when(partners.existsByNameIgnoreCase("Acme")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request(" Acme ")))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("PARTNER_NAME_TAKEN"));
        verify(partners, never()).saveAndFlush(any());
    }

    @Test
    void create_whenTheDatabaseRejectsADuplicateInARace_isStillA409() {
        when(partners.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("partner_name_unique"));

        assertThatThrownBy(() -> service.create(request("Acme")))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("PARTNER_NAME_TAKEN"));
    }

    @Test
    void delete_whenTheDatabaseRefusesBecauseOfOffers_is409() {
        Partner partner = PartnerBuilder.aPartner().build();
        UUID id = UUID.randomUUID();
        when(partners.findById(id)).thenReturn(Optional.of(partner));
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("offer_partner_fk")).when(partners).flush();

        assertThatThrownBy(() -> service.delete(id))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.getCode()).isEqualTo("PARTNER_HAS_OFFERS"));
    }

    @Test
    void feature_andUnfeature_flipTheFlag() {
        Partner partner = PartnerBuilder.aPartner().build();
        UUID id = UUID.randomUUID();
        when(partners.findById(id)).thenReturn(Optional.of(partner));
        when(partners.saveAndFlush(partner)).thenReturn(partner);

        assertThat(service.feature(id).featured()).isTrue();
        assertThat(service.unfeature(id).featured()).isFalse();
    }

    @Test
    void anUnknownId_is404() {
        UUID id = UUID.randomUUID();
        when(partners.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.update(id, request("x"))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(NotFoundException.class);
    }
}
