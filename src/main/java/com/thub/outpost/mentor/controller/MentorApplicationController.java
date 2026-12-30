package com.thub.outpost.mentor.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.mentor.dto.MentorApplicationRequest;
import com.thub.outpost.mentor.dto.MentorApplicationResponse;
import com.thub.outpost.mentor.service.ApplicationRateLimiter;
import com.thub.outpost.mentor.service.MentorApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The public "become a mentor" form (OP-040). No sign-in needed. */
@RestController
@RequestMapping("/api/v1/mentors")
@Tag(name = OpenApiConfig.MENTORS)
@SecurityRequirements // empty: overrides the global bearer requirement, so Swagger shows no lock here
public class MentorApplicationController {

    private final MentorApplicationService service;
    private final ApplicationRateLimiter rateLimiter;

    public MentorApplicationController(MentorApplicationService service, ApplicationRateLimiter rateLimiter) {
        this.service = service;
        this.rateLimiter = rateLimiter;
    }

    /**
     * The rate limit is checked here, after the body has been validated: a submission with a typo is rejected
     * before it can use up the applicant's hourly allowance. The address is the one Spring sees (see
     * ApplicationRateLimiter for the proxy caveat).
     */
    @PostMapping("/apply")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Apply to become a mentor (public, waits for T-Hub, max 5 per hour per address)")
    @ApiResponse(responseCode = "202", description = "Received; the application is PENDING")
    @ApiResponse(responseCode = "400", description = "Invalid field")
    @ApiResponse(responseCode = "409", description = "APPLICATION_ALREADY_PENDING")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED (see the Retry-After header)")
    public MentorApplicationResponse apply(@Valid @RequestBody MentorApplicationRequest request,
            HttpServletRequest http) {
        rateLimiter.check(http.getRemoteAddr());
        service.apply(request);
        return MentorApplicationResponse.pending();
    }
}
