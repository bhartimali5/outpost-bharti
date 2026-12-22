package com.thub.outpost.lookup.dto;

import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.entity.Stage;
import java.util.UUID;

/** A stage or sector as the admin sees it: unlike the public list, it includes sortOrder and the active flag. */
public record AdminLookupResponse(UUID id, String name, int sortOrder, boolean active) {

    public static AdminLookupResponse from(Stage stage) {
        return new AdminLookupResponse(stage.getId(), stage.getName(), stage.getSortOrder(), stage.isActive());
    }

    public static AdminLookupResponse from(Sector sector) {
        return new AdminLookupResponse(sector.getId(), sector.getName(), sector.getSortOrder(), sector.isActive());
    }
}
