package com.thub.outpost.founder.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.security.AuthenticatedFounder;
import com.thub.outpost.founder.service.FounderProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in founder's own account. Needs a valid access token. */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = OpenApiConfig.ME)
public class MeController {

    private final FounderProfileService profiles;

    public MeController(FounderProfileService profiles) {
        this.profiles = profiles;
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
}
