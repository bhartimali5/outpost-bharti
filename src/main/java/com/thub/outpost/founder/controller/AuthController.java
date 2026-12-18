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
    @Operation(summary = "Create an account with email and password",
            description = "Password: at least 10 characters. The new account is unverified and a verification "
                    + "email is sent; login works once the email is verified.")
    @ApiResponse(responseCode = "201", description = "Created. The body is the new founder (no tokens yet).")
    @ApiResponse(responseCode = "400", description = "Invalid email or password policy not met (errors[]).")
    @ApiResponse(responseCode = "409", description = "EMAIL_TAKEN: an account with this email already exists.")
    public ResponseEntity<FounderResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.signup(request));
    }

    @PostMapping("/verify")
    @Operation(summary = "Verify an email address with the token from the verification email")
    @ApiResponse(responseCode = "204", description = "Verified. The founder can now log in.")
    @ApiResponse(responseCode = "400", description = "TOKEN_INVALID: unknown, already used or expired.")
    public ResponseEntity<Void> verify(@Valid @RequestBody VerifyEmailRequest request) {
        emailVerification.verify(request.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Send the verification email again",
            description = "Always 200, whether or not the email has an account, so the endpoint cannot be used to "
                    + "find out which emails are registered. At most one email per minute per address.")
    @ApiResponse(responseCode = "200", description = "Accepted. An email is sent only if it makes sense.")
    public ResponseEntity<Void> resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        emailVerification.resend(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/login")
    @Operation(summary = "Log in with email and password")
    @ApiResponse(responseCode = "200", description = "An access token (30 min) and a refresh token (30 days).")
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

    @PostMapping("/forgot-password")
    @Operation(summary = "Ask for a password reset link by email",
            description = "Always 200, whether or not the email has an account. At most one email per minute per "
                    + "account. Founders who signed up with Google or LinkedIn use this to add a password.")
    @ApiResponse(responseCode = "200", description = "Accepted. An email is sent only if the account exists.")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordReset.requestReset(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Set a new password with the token from the reset email",
            description = "Same password policy as sign-up. Ends every session: all refresh tokens are revoked.")
    @ApiResponse(responseCode = "200", description = "Password changed. Log in with the new password.")
    @ApiResponse(responseCode = "400", description = "TOKEN_INVALID (unknown, used or expired), or the new password "
            + "does not meet the policy (errors[]).")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordReset.reset(request.token(), request.newPassword());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/oauth/exchange")
    // Hidden from Swagger: Google sign-in is not usable from Swagger (it needs a browser redirect through Google).
    // The endpoint still works; only the docs leave it out.
    @Hidden
    @Operation(summary = "Finish Google sign-in: trade the one-time login code for a token pair",
            description = "Google sign-in starts in the browser at GET /oauth2/authorization/google. After Google, "
                    + "the browser lands on the frontend's callback page with ?code=... (or ?error=CODE). The "
                    + "frontend posts that code here within 1 minute. Each code works once.")
    @ApiResponse(responseCode = "200", description = "The same access and refresh tokens as an email login.")
    @ApiResponse(responseCode = "401", description = "INVALID_LOGIN_CODE: unknown, used or expired.")
    public TokenResponse exchangeLoginCode(@Valid @RequestBody LoginCodeRequest request) {
        return auth.exchangeLoginCode(request.code());
    }
}
