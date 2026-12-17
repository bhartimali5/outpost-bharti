package com.thub.outpost.founder.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.IdentityResponse;
import com.thub.outpost.founder.dto.OnboardingRequest;
import com.thub.outpost.founder.security.AuthenticatedFounder;
import com.thub.outpost.founder.service.FounderProfileService;
import com.thub.outpost.founder.service.OnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in founder's own account. Needs a valid access token. */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = OpenApiConfig.ME)
public class MeController {

    private final FounderProfileService profiles;
    private final OnboardingService onboarding;

    public MeController(FounderProfileService profiles, OnboardingService onboarding) {
        this.profiles = profiles;
        this.onboarding = onboarding;
    }

    /**
     * {@code @AuthenticationPrincipal} hands us the principal JwtAuthFilter put in the SecurityContext. The id comes
     * from the verified token, never from the request, so a founder can only ever read their own account.
     */
    @GetMapping
    @Operation(summary = "The signed-in founder", description = "Includes onboarded, so the frontend knows whether "
            + "to show onboarding first.")
    @ApiResponse(responseCode = "200", description = "The founder.")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no valid access token.")
    public FounderResponse me(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me) {
        return profiles.get(me.id());
    }

    @PostMapping("/onboarding")
    @Operation(summary = "Complete the profile (once, after first sign-in)",
            description = "Everything except website is required. Until this succeeds, every other endpoint "
                    + "answers 403 ONBOARDING_REQUIRED (admins are never blocked). Stage and sector must be ids "
                    + "from the dropdown lists. Calling it again is a 409: use the profile edit instead.")
    @ApiResponse(responseCode = "200", description = "The updated founder, with onboarded: true.")
    @ApiResponse(responseCode = "400", description = "A required field is missing or invalid, or the stage or "
            + "sector does not exist (errors[] names each field).")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no valid access token.")
    @ApiResponse(responseCode = "409", description = "ALREADY_ONBOARDED.")
    public FounderResponse onboard(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me,
            @Valid @RequestBody OnboardingRequest request) {
        return onboarding.onboard(me.id(), request);
    }

    @GetMapping("/identities")
    @Operation(summary = "How the signed-in founder can sign in",
            description = "One entry per linked sign-in method (EMAIL, GOOGLE, LINKEDIN), oldest first. Signing in "
                    + "with Google using the email of an existing verified account adds GOOGLE here instead of "
                    + "creating a second account.")
    @ApiResponse(responseCode = "200", description = "The linked sign-in methods.")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED: no valid access token.")
    public List<IdentityResponse> identities(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me) {
        return profiles.identities(me.id());
    }
}
