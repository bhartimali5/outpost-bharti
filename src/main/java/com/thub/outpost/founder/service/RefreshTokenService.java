package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.UnauthorizedException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.RefreshToken;
import com.thub.outpost.founder.repository.RefreshTokenRepository;
import com.thub.outpost.founder.security.JwtProperties;
import com.thub.outpost.founder.security.OpaqueTokens;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh tokens: opaque random strings (not JWTs), valid 30 days, usable ONCE.
 *
 * <b>Rotation.</b> Using a refresh token revokes it; the caller gets a new one with the new access token.
 * <b>Reuse detection.</b> If an already-used token is presented again, someone else may have a copy (it was
 * stolen, or a client kept an old one). We cannot tell the real user from the thief, so we revoke every active
 * refresh token of that founder; both must log in again. This is the OAuth 2.0 security best-practice approach.
 */
@Service
@Transactional
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    private final RefreshTokenRepository tokens;
    private final JwtProperties properties;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository tokens, JwtProperties properties, Clock clock) {
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
    }

    /** Creates a new refresh token for the founder; returns the raw token (the only time it exists in plain text). */
    public String issue(Founder founder) {
        String raw = OpaqueTokens.newToken();
        tokens.save(new RefreshToken(founder, OpaqueTokens.sha256Hex(raw),
                clock.instant().plus(properties.refreshTokenTtl())));
        return raw;
    }

    /**
     * Uses up a refresh token and returns the founder it belongs to.
     *
     * noRollbackFor: when we detect reuse we revoke the founder's tokens AND then throw. A normal rollback on the
     * exception would undo that revocation, so this exception must not roll the transaction back.
     *
     * @throws UnauthorizedException (401) INVALID_REFRESH_TOKEN for an unknown, expired, revoked or reused token
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Founder consume(String rawToken) {
        Instant now = clock.instant();
        RefreshToken token = tokens.findByTokenHash(OpaqueTokens.sha256Hex(rawToken))
                .orElseThrow(RefreshTokenService::invalid);
        if (token.isRevoked()) {
            revokeAllAfterReuse(token, now);
            throw invalid();
        }
        if (token.isExpiredAt(now)) {
            throw invalid();
        }
        if (tokens.revokeIfActive(token.getId(), now) == 0) {
            // Another request revoked it between our read and this update: the same token was used twice at once.
            revokeAllAfterReuse(token, now);
            throw invalid();
        }
        return token.getFounder();
    }

    /** Ends every session of a founder (used by password reset and change, OP-019 and OP-024). */
    public int revokeAll(UUID founderId) {
        return tokens.revokeAllActiveFor(founderId, clock.instant());
    }

    private void revokeAllAfterReuse(RefreshToken token, Instant now) {
        UUID founderId = token.getFounder().getId(); // reading the id does not load the lazy founder
        int revoked = tokens.revokeAllActiveFor(founderId, now);
        log.warn("Refresh token reuse for founder {}: revoked {} active refresh token(s)", founderId, revoked);
    }

    private static UnauthorizedException invalid() {
        return new UnauthorizedException("INVALID_REFRESH_TOKEN", "The refresh token is invalid or expired; log in again");
    }
}
