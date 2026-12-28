package com.thub.outpost.lookup.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thub.outpost.lookup.dto.LookupItem;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.lookup.repository.StageRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The service only asks for the ACTIVE, ORDERED values and maps them to {id, name}. Which rows that query returns
 * is proven against a real Postgres in LookupIT.
 */
@ExtendWith(MockitoExtension.class)
class LookupServiceTest {

    @Mock
    StageRepository stageRepository;
    @Mock
    SectorRepository sectorRepository;

    @Test
    void stages_keepTheRepositoryOrder_andShowOnlyIdAndName() {
        Stage idea = withId(new Stage("Idea", 1));
        Stage growth = withId(new Stage("Growth", 4));
        when(stageRepository.findByActiveTrueOrderBySortOrderAscNameAsc()).thenReturn(List.of(idea, growth));

        List<LookupItem> result = new LookupService(stageRepository, sectorRepository).stages();

        assertThat(result).containsExactly(new LookupItem(idea.getId(), "Idea"), new LookupItem(growth.getId(), "Growth"));
        verifyNoInteractions(sectorRepository);
    }

    @Test
    void sectors_comeFromTheSectorRepository() {
        Sector fintech = new Sector("FinTech", 5);
        ReflectionTestUtils.setField(fintech, "id", UUID.randomUUID());
        when(sectorRepository.findByActiveTrueOrderBySortOrderAscNameAsc()).thenReturn(List.of(fintech));

        assertThat(new LookupService(stageRepository, sectorRepository).sectors())
                .containsExactly(new LookupItem(fintech.getId(), "FinTech"));
        verify(sectorRepository).findByActiveTrueOrderBySortOrderAscNameAsc();
        verifyNoInteractions(stageRepository);
    }

    @Test
    void noValues_isAnEmptyList() {
        when(stageRepository.findByActiveTrueOrderBySortOrderAscNameAsc()).thenReturn(List.of());

        assertThat(new LookupService(stageRepository, sectorRepository).stages()).isEmpty();
    }

    private static Stage withId(Stage stage) {
        ReflectionTestUtils.setField(stage, "id", UUID.randomUUID());
        return stage;
    }
}
