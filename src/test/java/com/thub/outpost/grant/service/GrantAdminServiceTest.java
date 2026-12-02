package com.thub.outpost.grant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.NotFoundException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.grant.dto.GrantRequest;
import com.thub.outpost.grant.dto.GrantResponse;
import com.thub.outpost.grant.entity.Grant;
import com.thub.outpost.grant.entity.GrantStatus;
import com.thub.outpost.grant.entity.GrantType;
import com.thub.outpost.grant.entity.IssuingBodyType;
import com.thub.outpost.grant.repository.GrantRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests of the admin service's business rules. No Spring and no database: the three repositories are
 * Mockito mocks, so each test controls exactly what "the database" returns and checks what the service does
 * with it. They run in milliseconds. (The same behaviour against a real Postgres is in AdminGrantControllerIT.)
 *
 * An {@link ArgumentCaptor} grabs the Grant the service passes to saveAndFlush, so a test can inspect exactly
 * what would have been written.
 */
@ExtendWith(MockitoExtension.class)
class GrantAdminServiceTest {

    @Mock
    GrantRepository grants;
    @Mock
    StageRepository stages;
    @Mock
    SectorRepository sectors;

    @Captor
    ArgumentCaptor<Grant> saved;

    GrantAdminService service;

    final UUID stageA = UUID.randomUUID();
    final UUID stageB = UUID.randomUUID();
    final UUID sectorA = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new GrantAdminService(grants, stages, sectors);
    }

    /** saveAndFlush returns the grant it was given, like the real repository does. */
    private void saveReturnsItsArgument() {
        when(grants.saveAndFlush(any(Grant.class))).thenAnswer(call -> call.getArgument(0));
    }

    // ---- create ----------------------------------------------------------------------------------

    @Nested
    class Create {

        @Test
        void aNewGrantIsAlwaysADraft() {
            saveReturnsItsArgument();

            GrantResponse response = service.create(request(List.of(), List.of()));

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isPublished()).isFalse();
            assertThat(saved.getValue().isExpired()).isFalse();
            assertThat(response.status()).isEqualTo(GrantStatus.DRAFT);
        }

        @Test
        void copiesEveryFieldFromTheRequest() {
            saveReturnsItsArgument();

            service.create(request(List.of(), List.of()));

            verify(grants).saveAndFlush(saved.capture());
            Grant grant = saved.getValue();
            assertThat(grant.getName()).isEqualTo("Seed Fund");
            assertThat(grant.getIssuingBody()).isEqualTo("DPIIT");
            assertThat(grant.getIssuingBodyType()).isEqualTo(IssuingBodyType.CENTRAL);
            assertThat(grant.getType()).isEqualTo(GrantType.GRANT);
            assertThat(grant.getAmountMin()).isEqualByComparingTo("100000");
            assertThat(grant.getAmountMax()).isEqualByComparingTo("500000");
            assertThat(grant.getAmountDisplay()).isEqualTo("Up to 5 lakh");
            assertThat(grant.getDeadline()).isEqualTo(LocalDate.of(2027, 1, 31));
            assertThat(grant.getSummary()).isEqualTo("summary");
            assertThat(grant.getEligibility()).isEqualTo("eligibility");
            assertThat(grant.getWhatIsFunded()).isEqualTo("what is funded");
            assertThat(grant.getHowToApply()).isEqualTo("how to apply");
            assertThat(grant.getSourceUrl()).isEqualTo("https://example.org");
        }

        @Test
        void attachesTheStagesAndSectorsThatExist() {
            saveReturnsItsArgument();
            Stage a = stage(stageA, "Idea", 1);
            Stage b = stage(stageB, "MVP", 2);
            Sector s = sector(sectorA, "FinTech");
            when(stages.findAllById(Set.of(stageA, stageB))).thenReturn(List.of(a, b));
            when(sectors.findAllById(Set.of(sectorA))).thenReturn(List.of(s));

            service.create(request(List.of(stageA, stageB), List.of(sectorA)));

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getStages()).containsExactlyInAnyOrder(a, b);
            assertThat(saved.getValue().getSectors()).containsExactly(s);
        }

        @Test
        void noIds_meansNoLookupQueryAtAll() {
            saveReturnsItsArgument();

            service.create(request(List.of(), List.of()));

            verifyNoInteractions(stages, sectors);
        }

        @Test
        void duplicateIds_areLookedUpOnce() {
            saveReturnsItsArgument();
            when(stages.findAllById(Set.of(stageA))).thenReturn(List.of(stage(stageA, "Idea", 1)));

            service.create(request(List.of(stageA, stageA, stageA), List.of()));

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getStages()).hasSize(1);
        }
    }

    // ---- validation of stage/sector ids and amounts ----------------------------------------------

    @Nested
    class Validation {

        @Test
        void anUnknownStageId_isAFieldError_andNothingIsSaved() {
            UUID unknown = UUID.randomUUID();
            when(stages.findAllById(Set.of(stageA, unknown))).thenReturn(List.of(stage(stageA, "Idea", 1)));

            assertThatThrownBy(() -> service.create(request(List.of(stageA, unknown), List.of())))
                    .isInstanceOfSatisfying(ValidationException.class, e -> {
                        assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED");
                        assertThat(e.getErrors()).singleElement().satisfies(issue -> {
                            assertThat(issue.field()).isEqualTo("stageIds");
                            assertThat(issue.message()).contains(unknown.toString()).doesNotContain(stageA.toString());
                        });
                    });
            verify(grants, never()).saveAndFlush(any());
        }

        @Test
        void anUnknownSectorId_isAFieldError() {
            UUID unknown = UUID.randomUUID();
            when(sectors.findAllById(Set.of(unknown))).thenReturn(List.of());

            assertThatThrownBy(() -> service.create(request(List.of(), List.of(unknown))))
                    .isInstanceOfSatisfying(ValidationException.class,
                            e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("sectorIds"));
        }

        @Test
        void minAboveMax_isAFieldErrorOnAmountMax() {
            GrantRequest request = request(List.of(), List.of(), new BigDecimal("900"), new BigDecimal("100"));

            assertThatThrownBy(() -> service.create(request))
                    .isInstanceOfSatisfying(ValidationException.class,
                            e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("amountMax"));
            verify(grants, never()).saveAndFlush(any());
        }

        @Test
        void minEqualToMax_isAllowed() {
            saveReturnsItsArgument();

            service.create(request(List.of(), List.of(), new BigDecimal("100"), new BigDecimal("100.00")));

            verify(grants).saveAndFlush(any());
        }

        @Test
        void onlyOneAmount_isAllowed() {
            saveReturnsItsArgument();

            service.create(request(List.of(), List.of(), new BigDecimal("100"), null));
            service.create(request(List.of(), List.of(), null, new BigDecimal("100")));

            verify(grants, org.mockito.Mockito.times(2)).saveAndFlush(any());
        }

        @Test
        void everyProblemIsReportedTogether() {
            UUID unknownStage = UUID.randomUUID();
            UUID unknownSector = UUID.randomUUID();
            when(stages.findAllById(Set.of(unknownStage))).thenReturn(List.of());
            when(sectors.findAllById(Set.of(unknownSector))).thenReturn(List.of());
            GrantRequest request = request(List.of(unknownStage), List.of(unknownSector),
                    new BigDecimal("9"), new BigDecimal("1"));

            assertThatThrownBy(() -> service.create(request))
                    .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getErrors())
                            .extracting(FieldIssue::field).containsExactlyInAnyOrder("amountMax", "stageIds", "sectorIds"));
        }

        @Test
        void update_withAnUnknownStageId_leavesTheGrantUntouched() {
            Grant existing = existingGrant();
            existing.addStage(stage(stageA, "Idea", 1));
            UUID unknown = UUID.randomUUID();
            when(grants.findById(existing.getId())).thenReturn(Optional.of(existing));
            when(stages.findAllById(Set.of(unknown))).thenReturn(List.of());

            assertThatThrownBy(() -> service.update(existing.getId(), request(List.of(unknown), List.of())))
                    .isInstanceOf(ValidationException.class);

            assertThat(existing.getStages()).extracting(Stage::getId).containsExactly(stageA);
            assertThat(existing.getEligibility()).isEqualTo("old eligibility"); // optional fields not copied either
            verify(grants, never()).saveAndFlush(any());
        }
    }

    // ---- update ----------------------------------------------------------------------------------

    @Nested
    class Update {

        @Test
        void replacesEveryContentField_andClearsOmittedOnes() {
            Grant existing = existingGrant();
            existing.addStage(stage(stageA, "Idea", 1));
            when(grants.findById(existing.getId())).thenReturn(Optional.of(existing));
            saveReturnsItsArgument();
            GrantRequest replacement = new GrantRequest("New name", "New body", IssuingBodyType.STATE,
                    GrantType.SCHEME, null, null, null, null, "new summary", null, null, null,
                    "https://new.example.org", List.of(), List.of());

            service.update(existing.getId(), replacement);

            verify(grants).saveAndFlush(saved.capture());
            Grant grant = saved.getValue();
            assertThat(grant.getName()).isEqualTo("New name");
            assertThat(grant.getIssuingBodyType()).isEqualTo(IssuingBodyType.STATE);
            assertThat(grant.getType()).isEqualTo(GrantType.SCHEME);
            assertThat(grant.getSourceUrl()).isEqualTo("https://new.example.org");
            assertThat(grant.getEligibility()).isNull();
            assertThat(grant.getDeadline()).isNull();
            assertThat(grant.getStages()).isEmpty();
        }

        @Test
        void doesNotChangeThePublishedOrExpiredFlags() {
            Grant existing = existingGrant();
            existing.publish();
            existing.expire();
            when(grants.findById(existing.getId())).thenReturn(Optional.of(existing));
            saveReturnsItsArgument();

            service.update(existing.getId(), request(List.of(), List.of()));

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isPublished()).isTrue();
            assertThat(saved.getValue().isExpired()).isTrue();
        }

        @Test
        void modifiesTheExistingStageSetInPlace() {
            Grant existing = existingGrant();
            Set<Stage> originalSet = existing.getStages();
            Stage b = stage(stageB, "MVP", 2);
            when(grants.findById(existing.getId())).thenReturn(Optional.of(existing));
            when(stages.findAllById(Set.of(stageB))).thenReturn(List.of(b));
            saveReturnsItsArgument();

            service.update(existing.getId(), request(List.of(stageB), List.of()));

            // Same Set object, new contents: Hibernate tracks the original collection.
            assertThat(existing.getStages()).isSameAs(originalSet).containsExactly(b);
        }

        @Test
        void unknownId_isNotFound() {
            UUID id = UUID.randomUUID();
            when(grants.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.update(id, request(List.of(), List.of())))
                    .isInstanceOfSatisfying(NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("GRANT_NOT_FOUND"));
            verify(grants, never()).saveAndFlush(any());
        }
    }

    // ---- publish / unpublish / expire ------------------------------------------------------------

    @Nested
    class StateChanges {

        @Test
        void publish_setsPublished() {
            Grant draft = existingGrant();
            when(grants.findById(draft.getId())).thenReturn(Optional.of(draft));
            saveReturnsItsArgument();

            GrantResponse response = service.publish(draft.getId());

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isPublished()).isTrue();
            assertThat(response.status()).isEqualTo(GrantStatus.PUBLISHED);
        }

        @Test
        void publish_isHarmlessOnAnAlreadyPublishedGrant() {
            Grant published = existingGrant();
            published.publish();
            when(grants.findById(published.getId())).thenReturn(Optional.of(published));
            saveReturnsItsArgument();

            assertThat(service.publish(published.getId()).published()).isTrue();
        }

        @Test
        void unpublish_returnsTheGrantToDraft() {
            Grant published = existingGrant();
            published.publish();
            when(grants.findById(published.getId())).thenReturn(Optional.of(published));
            saveReturnsItsArgument();

            GrantResponse response = service.unpublish(published.getId());

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isPublished()).isFalse();
            assertThat(response.status()).isEqualTo(GrantStatus.DRAFT);
        }

        @Test
        void expire_setsExpired_andLeavesPublishedAsItWas() {
            Grant published = existingGrant();
            published.publish();
            when(grants.findById(published.getId())).thenReturn(Optional.of(published));
            saveReturnsItsArgument();

            GrantResponse response = service.expire(published.getId());

            verify(grants).saveAndFlush(saved.capture());
            assertThat(saved.getValue().isExpired()).isTrue();
            assertThat(saved.getValue().isPublished()).isTrue();
            assertThat(response.status()).isEqualTo(GrantStatus.EXPIRED);
        }

        @Test
        void eachActionOnAnUnknownId_isNotFound_andSavesNothing() {
            UUID id = UUID.randomUUID();
            when(grants.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.publish(id)).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> service.unpublish(id)).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> service.expire(id)).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
            verify(grants, never()).saveAndFlush(any());
        }
    }

    // ---- delete and list -------------------------------------------------------------------------

    @Nested
    class DeleteAndList {

        @Test
        void delete_removesTheGrantItFound() {
            Grant existing = existingGrant();
            when(grants.findById(existing.getId())).thenReturn(Optional.of(existing));

            service.delete(existing.getId());

            verify(grants).delete(existing);
        }

        @Test
        void delete_unknownId_isNotFound_andDeletesNothing() {
            UUID id = UUID.randomUUID();
            when(grants.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.delete(id)).isInstanceOf(NotFoundException.class);
            verify(grants, never()).delete(any(Grant.class)); // any(Grant.class): delete(Specification) also exists
        }

        @Test
        void list_withoutStatus_returnsEverything() {
            Pageable page = PageRequest.of(0, 20);
            when(grants.findAll(page)).thenReturn(new PageImpl<>(List.of(existingGrant()), page, 1));

            assertThat(service.list(null, page).totalElements()).isEqualTo(1);
        }

        @Test
        void list_routesEachStatusToItsQuery() {
            Pageable page = PageRequest.of(0, 20);
            when(grants.findByPublishedTrueAndExpiredFalse(page)).thenReturn(new PageImpl<>(List.of(), page, 0));
            when(grants.findByPublishedFalseAndExpiredFalse(page)).thenReturn(new PageImpl<>(List.of(), page, 0));
            when(grants.findByExpiredTrue(page)).thenReturn(new PageImpl<>(List.of(), page, 0));

            service.list(GrantStatus.PUBLISHED, page);
            service.list(GrantStatus.DRAFT, page);
            service.list(GrantStatus.EXPIRED, page);

            verify(grants).findByPublishedTrueAndExpiredFalse(page);
            verify(grants).findByPublishedFalseAndExpiredFalse(page);
            verify(grants).findByExpiredTrue(page);
        }

        @Test
        void list_rejectsBadPagingBeforeTouchingTheDatabase() {
            assertThatThrownBy(() -> service.list(null, PageRequest.of(0, 51))).isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> service.list(null, PageRequest.of(0, 20, org.springframework.data.domain.Sort.by("summary"))))
                    .isInstanceOf(ValidationException.class);
            verifyNoInteractions(grants);
        }
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private GrantRequest request(List<UUID> stageIds, List<UUID> sectorIds) {
        return request(stageIds, sectorIds, new BigDecimal("100000"), new BigDecimal("500000"));
    }

    private GrantRequest request(List<UUID> stageIds, List<UUID> sectorIds, BigDecimal min, BigDecimal max) {
        return new GrantRequest("Seed Fund", "DPIIT", IssuingBodyType.CENTRAL, GrantType.GRANT,
                min, max, "Up to 5 lakh", LocalDate.of(2027, 1, 31), "summary", "eligibility",
                "what is funded", "how to apply", "https://example.org", stageIds, sectorIds);
    }

    /** A grant as if loaded from the database: it has an id and some existing content. */
    private Grant existingGrant() {
        Grant grant = new Grant("Old name", "Old body", IssuingBodyType.CENTRAL, GrantType.GRANT,
                "old summary", "https://old.example.org");
        grant.setEligibility("old eligibility");
        ReflectionTestUtils.setField(grant, "id", UUID.randomUUID()); // ids are normally set by Hibernate
        return grant;
    }

    private static Stage stage(UUID id, String name, int sortOrder) {
        Stage stage = new Stage(name, sortOrder);
        ReflectionTestUtils.setField(stage, "id", id);
        return stage;
    }

    private static Sector sector(UUID id, String name) {
        Sector sector = new Sector(name, 1);
        ReflectionTestUtils.setField(sector, "id", id);
        return sector;
    }
}
