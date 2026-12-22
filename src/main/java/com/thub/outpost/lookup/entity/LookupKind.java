package com.thub.outpost.lookup.entity;

import com.thub.outpost.common.error.NotFoundException;

/** The two lookup lists, as they appear in admin URLs: /api/v1/admin/lookups/stages and .../sectors. */
public enum LookupKind {
    STAGES,
    SECTORS;

    /** "stages" or "sectors", exactly. Anything else is an unknown URL, so 404. */
    public static LookupKind fromPath(String path) {
        return switch (path) {
            case "stages" -> STAGES;
            case "sectors" -> SECTORS;
            default -> throw new NotFoundException("Lookup list", path);
        };
    }
}
