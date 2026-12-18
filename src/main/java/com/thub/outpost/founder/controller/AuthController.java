package com.thub.outpost.founder.controller;

import com.thub.outpost.common.OpenApiConfig;
import com.thub.outpost.founder.dto.ForgotPasswordRequest;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.LoginCodeRequest;
import com.thub.outpost.founder.dto.LoginRequest;
import com.thub.outpost.founder.dto.RefreshRequest;
import com.thub.outpost.founder.dto.ResendVerificationRequest;
import com.thub.outpost.founder.dto.ResetPasswordRequest;
import com.thub.outpost.founder.dto.SignupRequest;
import com.thub.outpost.founder.dto.TokenResponse;
import com.thub.outpost.founder.dto.VerifyEmailRequest;
import com.thub.outpost.founder.service.AuthService;
import com.thub.outpost.founder.service.EmailVerificationService;
import com.thub.outpost.founder.service.PasswordResetService;
import io.swagger.v3.oas.annotations.Hidden;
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

/** Public endpoints (no token needed): sign-up, email verification, login, refresh and password reset. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = OpenApiConfig.AUTH)
@SecurityRequirements // empty: overrides the global bearer requirement, so Swagger shows no lock on these
public class AuthController {

    private final AuthService auth;
    private final EmailVerificationService emailVerification;
    private final PasswordResetService passwordReset;

    public AuthController(AuthService auth, EmailVerificationService emailVerification,
            PasswordResetService passwordReset) {
        this.auth = auth;
        this.emailVerification = emailVerification;
        this.passwordReset = passwordReset;
    }

    @PostMapping("/signup")
    @Operation(summary = "Sign up with email and password (sends a verification email)")
    @ApiResponse(responseCode = "201", description = "Account created, unverified")
    @ApiResponse(responseCode = "400", description = "Invalid email or password")
    @ApiResponse(responseCode = "409", description = "EMAIL_TAKEN")
    public ResponseEntity<FounderResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.signup(request));
    }

    @PostMapping("/verify")
    @Operation(summary = "Verify an email with the token from the email")
    @ApiResponse(responseCode = "204", description = "Verified")
    @ApiResponse(responseCode = "400", description = "TOKEN_INVALID")
    public ResponseEntity<Void> verify(@Valid @RequestBody VerifyEmailRequest request) {
        emailVerification.verify(request.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Resend the verification email (max one per minute)")
    @ApiResponse(responseCode = "200", description = "Always 200")
    public ResponseEntity<Void> resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        emailVerification.resend(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/login")
    @Operation(summary = "Log in with email and password")
    @ApiResponse(responseCode = "200", description = "Access token (30 min) and refresh token (30 days)")
    @ApiResponse(responseCode = "401", description = "INVALID_CREDENTIALS")
    @ApiResponse(responseCode = "403", description = "EMAIL_NOT_VERIFIED")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return auth.login(request);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Trade a refresh token for a new token pair (each works once)")
    @ApiResponse(responseCode = "200", description = "New token pair")
    @ApiResponse(responseCode = "401", description = "INVALID_REFRESH_TOKEN")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return auth.refresh(request);
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Email a password reset link (max one per minute)")
    @ApiResponse(responseCode = "200", description = "Always 200")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordReset.requestReset(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Set a new password with the token from the email (logs out everywhere)")
    @ApiResponse(responseCode = "200", description = "Password changed")
    @ApiResponse(responseCode = "400", description = "TOKEN_INVALID or invalid password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordReset.reset(request.token(), request.newPassword());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/oauth/exchange")
    // Hidden from Swagger: Google sign-in is not usable from Swagger (it needs a browser redirect through Google).
    // The endpoint still works; only the docs leave it out.
    @Hidden
    @Operation(summary = "Trade the one-time Google login code for a token pair")
    @ApiResponse(responseCode = "200", description = "Token pair")
    @ApiResponse(responseCode = "401", description = "INVALID_LOGIN_CODE")
    public TokenResponse exchangeLoginCode(@Valid @RequestBody LoginCodeRequest request) {
        return auth.exchangeLoginCode(request.code());
    }
}
