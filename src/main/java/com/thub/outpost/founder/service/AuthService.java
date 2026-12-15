package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ForbiddenException;
import com.thub.outpost.common.error.UnauthorizedException;
import com.thub.outpost.common.error.ValidationException;
import com.thub.outpost.founder.dto.FounderResponse;
import com.thub.outpost.founder.dto.LoginRequest;
import com.thub.outpost.founder.dto.RefreshRequest;
import com.thub.outpost.founder.dto.SignupRequest;
import com.thub.outpost.founder.dto.TokenResponse;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.TokenService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Email/password sign-up, login, and token refresh (OP-017). */
@Service
@Transactional
public class AuthService {

    /** BCrypt only uses the first 72 bytes of a password; Spring's encoder refuses longer ones. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final FounderRepository founders;
    private final FounderAccountService accounts;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final RefreshTokenService refreshTokens;
    private final EmailVerificationService emailVerification;

    /**
     * A real BCrypt hash of a throwaway value, made once at startup. Login compares against it when the email is
     * unknown, so "no such account" takes as long as "wrong password" and response times reveal nothing.
     */
    private final String dummyHash;

    public AuthService(FounderRepository founders, FounderAccountService accounts, PasswordEncoder passwordEncoder,
            TokenService tokens, RefreshTokenService refreshTokens, EmailVerificationService emailVerification) {
        this.founders = founders;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.refreshTokens = refreshTokens;
        this.emailVerification = emailVerification;
        this.dummyHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    /**
     * Creates an unverified FOUNDER with a BCrypt password hash and an EMAIL identity, and sends the verification
     * email (after commit, in the background). No access tokens: the email must be verified first.
     *
     * @throws ConflictException (409) EMAIL_TAKEN, via FounderAccountService
     */
    public FounderResponse signup(SignupRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ValidationException("VALIDATION_FAILED", "Validation failed",
                    List.of(new FieldIssue("password", "must be at most " + MAX_PASSWORD_BYTES + " bytes")));
        }
        Founder founder = new Founder(request.email(), Role.FOUNDER); // defaults: unverified, not onboarded
        founder.setPasswordHash(passwordEncoder.encode(request.password()));
        founder.addIdentity(IdentityProvider.EMAIL, founder.getEmail()); // for EMAIL, the subject is the email
        Founder created = accounts.create(founder);
        emailVerification.startFor(created);
        return FounderResponse.from(created);
    }

    /**
     * Order matters:
     * <ol>
     *   <li>Wrong password, unknown email, or an account without a password: the SAME 401, so the response never
     *       reveals whether an email is registered.</li>
     *   <li>Only with the right password do we say the email is unverified (403). Checking that first would tell
     *       anyone typing an email address whether it has an account.</li>
     * </ol>
     */
    public TokenResponse login(LoginRequest request) {
        Optional<Founder> found = founders.findByEmail(Founder.normalizeEmail(request.email()));
        if (!passwordMatches(found, request.password())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password");
        }
        Founder founder = found.orElseThrow();
        if (!founder.isEmailVerified()) {
            throw new ForbiddenException("EMAIL_NOT_VERIFIED", "Verify your email address before signing in");
        }
        return issueTokens(founder);
    }

    /**
     * Uses up the refresh token and returns a new pair. Not rolled back on 401, so a reuse-triggered revocation
     * inside RefreshTokenService stays saved (see RefreshTokenService.consume).
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public TokenResponse refresh(RefreshRequest request) {
        return issueTokens(refreshTokens.consume(request.refreshToken()));
    }

    private boolean passwordMatches(Optional<Founder> founder, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            return false; // no stored password can be this long
        }
        Optional<String> storedHash = founder.filter(Founder::hasPassword).map(Founder::getPasswordHash);
        // Always run one BCrypt comparison, against the dummy hash when there is no real one (constant timing).
        boolean matches = passwordEncoder.matches(password, storedHash.orElse(dummyHash));
        return storedHash.isPresent() && matches;
    }

    private TokenResponse issueTokens(Founder founder) {
        String accessToken = tokens.issueAccessToken(founder.getId(), founder.getRole(), founder.getEmail());
        String refreshToken = refreshTokens.issue(founder);
        return new TokenResponse(accessToken, refreshToken, tokens.accessTokenTtl().toSeconds());
    }
}
