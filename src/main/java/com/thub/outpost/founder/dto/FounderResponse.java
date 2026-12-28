package com.thub.outpost.founder.dto;

import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.lookup.dto.LookupItem;
import java.util.UUID;

/**
 * A founder as the API shows them (GET /api/v1/me, and the sign-up response). Never contains the password hash:
 * DtoContractTest fails if any DTO gets a hash field.
 *
 * {@code onboarded} tells the frontend whether to show the onboarding form first (OP-023).
 * {@link #from(Founder)} reads the lazy stage and sector, so call it inside a transaction.
 */
public record FounderResponse(
        UUID id,
        String email,
        boolean emailVerified,
        Role role,
        boolean onboarded,
        String founderName,
        String startupName,
        LookupItem stage,
        LookupItem sector,
        String city,
        String website) {

    public static FounderResponse from(Founder founder) {
        return new FounderResponse(
                founder.getId(),
                founder.getEmail(),
                founder.isEmailVerified(),
                founder.getRole(),
                founder.isOnboarded(),
                founder.getFounderName(),
                founder.getStartupName(),
                founder.getStage() == null ? null : LookupItem.from(founder.getStage()),
                founder.getSector() == null ? null : LookupItem.from(founder.getSector()),
                founder.getCity(),
                founder.getWebsite());
    }
}
