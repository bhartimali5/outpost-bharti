package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.UnauthorizedException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.LoginCode;
import com.thub.outpost.founder.repository.LoginCodeRepository;
import com.thub.outpost.founder.security.OAuthProperties;
import com.thub.outpost.founder.security.OpaqueTokens;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One-time login codes: issued after Google/LinkedIn sign-in, exchanged once for the token pair (OP-020). */
@Service
@Transactional
public class LoginCodeService {

    private final LoginCodeRepository codes;
    private final OAuthProperties properties;
    private final Clock clock;

    public LoginCodeService(LoginCodeRepository codes, OAuthProperties properties, Clock clock) {
        this.codes = codes;
        this.properties = properties;
        this.clock = clock;
    }

    /** Returns the raw code; only its hash is stored. */
    public String issue(Founder founder) {
        String raw = OpaqueTokens.newToken();
        codes.save(new LoginCode(founder, OpaqueTokens.sha256Hex(raw), clock.instant().plus(properties.loginCodeTtl())));
        return raw;
    }

    /**
     * Uses up a code and returns its founder.
     *
     * @throws UnauthorizedException (401) INVALID_LOGIN_CODE for an unknown, used or expired code
     */
    public Founder consume(String rawCode) {
        Instant now = clock.instant();
        LoginCode code = codes.findByTokenHash(OpaqueTokens.sha256Hex(rawCode)).orElseThrow(LoginCodeService::invalid);
        if (code.isUsed() || code.isExpiredAt(now) || codes.markUsedIfUnused(code.getId(), now) == 0) {
            throw invalid();
        }
        return code.getFounder();
    }

    private static UnauthorizedException invalid() {
        return new UnauthorizedException("INVALID_LOGIN_CODE", "The login code is invalid or has expired; sign in again");
    }
}
