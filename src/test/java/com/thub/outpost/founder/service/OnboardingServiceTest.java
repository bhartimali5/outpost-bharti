package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.OnboardingRequest;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** The onboarding rules without Spring or a database. */
@ExtendWith(MockitoExtension.class)
class OnboardingServiceTest {

    @Mock
    FounderRepository founders;
    @Mock
    StageRepository stages;
    @Mock
    SectorRepository sectors;

    OnboardingService service;
    Founder founder;
    Stage stage;
    Sector sector;

    @BeforeEach
    void setUp() {
        service = new OnboardingService(founders, stages, sectors);
        founder = withId(new Founder("asha@example.com", Role.FOUNDER));
        stage = new Stage("Idea", 1);
        sector = new Sector("FinTech", 1);
        ReflectionTestUtils.setField(stage, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(sector, "id", UUID.randomUUID());
    }

    private OnboardingRequest request(String website) {
        return new OnboardingRequest("  Asha Rao ", " Acme Labs  ", stage.getId(), sector.getId(), " Hyderabad ", website);
    }

    private void everythingExists() {
        when(founders.findById(founder.getId())).thenReturn(Optional.of(founder));
        when(stages.findById(stage.getId())).thenReturn(Optional.of(stage));
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));
    }

    @Test
    void savesTheProfile_trimmed_andMarksTheFounderOnboarded() {
        everythingExists();

        FounderResponse response = service.onboard(founder.getId(), request("https://acme.example"));

        assertThat(founder.isOnboarded()).isTrue();
        assertThat(founder.getFounderName()).isEqualTo("Asha Rao");
        assertThat(founder.getStartupName()).isEqualTo("Acme Labs");
        assertThat(founder.getCity()).isEqualTo("Hyderabad");
        assertThat(founder.getStage()).isSameAs(stage);
        assertThat(founder.getSector()).isSameAs(sector);
        assertThat(founder.getWebsite()).isEqualTo("https://acme.example");
        assertThat(response.onboarded()).isTrue();
        assertThat(response.stage().name()).isEqualTo("Idea");
        verify(founders).flush();
    }

    @Test
    void theWebsiteIsOptional_aMissingOrBlankOneIsStoredAsNull() {
        everythingExists();
        service.onboard(founder.getId(), request(null));
        assertThat(founder.getWebsite()).isNull();

        Founder other = withId(new Founder("ravi@example.com", Role.FOUNDER));
        when(founders.findById(other.getId())).thenReturn(Optional.of(other));
        service.onboard(other.getId(), request("   "));
        assertThat(other.getWebsite()).isNull();
    }

    @Test
    void anAlreadyOnboardedFounder_is409_andNothingIsChanged() {
        founder.setFounderName("Original Name");
        founder.markOnboarded();
        when(founders.findById(founder.getId())).thenReturn(Optional.of(founder));

        assertThatThrownBy(() -> service.onboard(founder.getId(), request(null)))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ALREADY_ONBOARDED"));
        assertThat(founder.getFounderName()).isEqualTo("Original Name");
        verify(founders, never()).flush();
    }

    @Test
    void anUnknownStage_isAFieldError_andTheFounderStaysNotOnboarded() {
        when(founders.findById(founder.getId())).thenReturn(Optional.of(founder));
        when(stages.findById(stage.getId())).thenReturn(Optional.empty());
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));

        assertThatThrownBy(() -> service.onboard(founder.getId(), request(null)))
                .isInstanceOfSatisfying(ValidationException.class,
                        e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("stageId"));
        assertThat(founder.isOnboarded()).isFalse();
        assertThat(founder.getFounderName()).isNull();
    }

    @Test
    void aDeactivatedSector_isRefusedLikeAnUnknownOne() {
        ReflectionTestUtils.setField(sector, "active", false);
        when(founders.findById(founder.getId())).thenReturn(Optional.of(founder));
        when(stages.findById(stage.getId())).thenReturn(Optional.of(stage));
        when(sectors.findById(sector.getId())).thenReturn(Optional.of(sector));

        assertThatThrownBy(() -> service.onboard(founder.getId(), request(null)))
                .isInstanceOfSatisfying(ValidationException.class,
                        e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("sectorId"));
    }

    @Test
    void bothProblemsAreReportedTogether() {
        when(founders.findById(founder.getId())).thenReturn(Optional.of(founder));
        when(stages.findById(stage.getId())).thenReturn(Optional.empty());
        when(sectors.findById(sector.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.onboard(founder.getId(), request(null)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getErrors())
                        .extracting(FieldIssue::field).containsExactlyInAnyOrder("stageId", "sectorId"));
    }

    @Test
    void aFounderWhoDoesNotExist_is404() {
        UUID id = UUID.randomUUID();
        when(founders.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.onboard(id, request(null))).isInstanceOf(NotFoundException.class);
    }

    private static Founder withId(Founder founder) {
        ReflectionTestUtils.setField(founder, "id", UUID.randomUUID());
        return founder;
    }
}
