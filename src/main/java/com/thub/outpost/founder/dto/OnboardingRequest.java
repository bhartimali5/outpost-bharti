package com.thub.outpost.founder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.hibernate.validator.constraints.URL;

/**
 * POST /api/v1/me/onboarding: the short profile every founder fills in once, right after first sign-in (spec p.2).
 * Everything except the website is required and cannot be skipped. Stage and sector are ids from the dropdown
 * lists (they must exist and be active); the check needs the database, so it is done in OnboardingService.
 *
 * @param website optional; when given it must be an http(s) address, for example https://acme.example.
 *                A blank value (what an empty form field sends) counts as "not given".
 */
public record OnboardingRequest(
        @NotBlank @Size(max = 255) String founderName,
        @NotBlank @Size(max = 255) String startupName,
        @NotNull UUID stageId,
        @NotNull UUID sectorId,
        @NotBlank @Size(max = 100) String city,
        @Size(max = 2048) @URL(regexp = "^https?://.+") String website) {

    /**
     * Runs when the JSON is turned into this record, BEFORE validation. Needed because @URL with a custom pattern
     * rejects an empty string, and an optional field that the frontend sends as "" must not be an error.
     */
    public OnboardingRequest {
        website = website == null || website.isBlank() ? null : website.trim();
    }
}
