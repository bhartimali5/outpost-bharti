package com.thub.outpost.founder.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.founder.dto.ChangePasswordRequest;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.IdentityResponse;
import com.thub.outpost.founder.dto.OnboardingRequest;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.security.AuthenticatedFounder;
import com.thub.outpost.founder.service.AccountSecurityService;
import com.thub.outpost.founder.service.FounderProfileService;
import com.thub.outpost.founder.service.OnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
    private final AccountSecurityService security;

    public MeController(FounderProfileService profiles, OnboardingService onboarding,
            AccountSecurityService security) {
        this.profiles = profiles;
        this.onboarding = onboarding;
        this.security = security;
    }

    /**
     * {@code @AuthenticationPrincipal} hands us the principal JwtAuthFilter put in the SecurityContext. The id comes
     * from the verified token, never from the request, so a founder can only ever read their own account.
     */
    @GetMapping
    @Operation(summary = "The signed-in founder")
    @ApiResponse(responseCode = "200", description = "The founder")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED")
    public FounderResponse me(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me) {
        return profiles.get(me.id());
    }

    @PostMapping("/onboarding")
    @Operation(summary = "Complete the profile (required before other endpoints)")
    @ApiResponse(responseCode = "200", description = "Onboarded")
    @ApiResponse(responseCode = "400", description = "Missing or invalid field")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED")
    @ApiResponse(responseCode = "409", description = "ALREADY_ONBOARDED")
    public FounderResponse onboard(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me,
            @Valid @RequestBody OnboardingRequest request) {
        return onboarding.onboard(me.id(), request);
    }

    @GetMapping("/identities")
    @Operation(summary = "The signed-in founder's linked sign-in methods")
    @ApiResponse(responseCode = "200", description = "Linked sign-in methods")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED")
    public List<IdentityResponse> identities(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me) {
        return profiles.identities(me.id());
    }

    /**
     * The body is a raw JSON tree, not a DTO, so "field not sent" (keep it) can be told from "field is null" (clear
     * it). See ProfilePatch.
     */
    @PatchMapping
    @Operation(summary = "Edit the profile: send only the fields to change (email cannot be changed)")
    @ApiResponse(responseCode = "200", description = "The updated founder")
    @ApiResponse(responseCode = "400", description = "Invalid, unknown or removed field")
    @ApiResponse(responseCode = "401", description = "UNAUTHENTICATED")
    public FounderResponse updateProfile(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me,
            @RequestBody JsonNode body) {
        return profiles.update(me.id(), body);
    }

    @PutMapping("/password")
    @Operation(summary = "Change the password (logs out every session)")
    @ApiResponse(responseCode = "204", description = "Password changed")
    @ApiResponse(responseCode = "400", description = "CURRENT_PASSWORD_INVALID or invalid new password")
    @ApiResponse(responseCode = "409", description = "NO_PASSWORD")
    public ResponseEntity<Void> changePassword(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me,
            @Valid @RequestBody ChangePasswordRequest request) {
        security.changePassword(me.id(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/identities/{provider}")
    @Operation(summary = "Unlink a sign-in method (EMAIL, GOOGLE or LINKEDIN), never the last one")
    @ApiResponse(responseCode = "204", description = "Unlinked")
    @ApiResponse(responseCode = "404", description = "IDENTITY_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "LAST_SIGN_IN_METHOD")
    public ResponseEntity<Void> unlink(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedFounder me,
            @PathVariable IdentityProvider provider) {
        security.unlink(me.id(), provider);
        return ResponseEntity.noContent().build();
    }
}
