package com.thub.outpost.lookup.repository;

import com.thub.outpost.lookup.entity.Sector;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SectorRepository extends JpaRepository<Sector, UUID> {

    /** The dropdown: active values only, in the order T-Hub set (sort_order), then by name. */
    List<Sector> findByActiveTrueOrderBySortOrderAscNameAsc();

    /** Every value, active or not, in dropdown order: the admin view. */
    List<Sector> findAllByOrderBySortOrderAscNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    /** The highest sort_order in use, so a new value can go last. */
    @Query("select max(x.sortOrder) from Sector x")
    Optional<Integer> findMaxSortOrder();
}
