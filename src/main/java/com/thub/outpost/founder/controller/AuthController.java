package com.thub.outpost.founder.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.LoginRequest;
import com.thub.outpost.founder.dto.RefreshRequest;
import com.thub.outpost.founder.dto.SignupRequest;
import com.thub.outpost.founder.dto.TokenResponse;
import com.thub.outpost.founder.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoints (no token needed): sign-up, login and refresh. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = OpenApiConfig.AUTH)
@SecurityRequirements // empty: overrides the global bearer requirement, so Swagger shows no lock on these
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/signup")
    @Operation(summary = "Create an account with email and password",
            description = "Password: at least 10 characters. The new account is unverified; login works after "
                    + "the email is verified (OP-018).")
    @ApiResponse(responseCode = "201", description = "Created. The body is the new founder (no tokens yet).")
    @ApiResponse(responseCode = "400", description = "Invalid email or password policy not met (errors[]).")
    @ApiResponse(responseCode = "409", description = "EMAIL_TAKEN: an account with this email already exists.")
    public ResponseEntity<FounderResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.signup(request));
    }

    @PostMapping("/login")
    @Operation(summary = "Log in with email and password")
    @ApiResponse(responseCode = "200", description = "An access token (15 min) and a refresh token (30 days).")
    @ApiResponse(responseCode = "401", description = "INVALID_CREDENTIALS. The same answer for a wrong password "
            + "and an unknown email, on purpose.")
    @ApiResponse(responseCode = "403", description = "EMAIL_NOT_VERIFIED: correct password, email not verified yet.")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return auth.login(request);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Trade a refresh token for a new token pair",
            description = "Each refresh token works once. Reusing an old one revokes all of this account's "
                    + "refresh tokens.")
    @ApiResponse(responseCode = "200", description = "A new access token and a new refresh token.")
    @ApiResponse(responseCode = "401", description = "INVALID_REFRESH_TOKEN: unknown, expired, used or revoked.")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return auth.refresh(request);
    }
}
