package com.thub.outpost.founder.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * One-time tokens that are random strings, not JWTs: refresh tokens (OP-017), email verification (OP-018),
 * and password reset (OP-019). Same rules for all of them:
 * <ul>
 *   <li>256 random bits from SecureRandom (a cryptographic generator; java.util.Random is predictable), so nobody
 *       can guess one.</li>
 *   <li>URL-safe Base64, so a token can go straight into a link.</li>
 *   <li>The database stores only {@link #sha256Hex}. A fast, unsalted hash is right here: the token has nothing to
 *       guess, and the same token must always produce the same hash so it can be looked up.</li>
 * </ul>
 */
public final class OpaqueTokens {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;

    private OpaqueTokens() {
    }

    public static String newToken() {
        byte[] random = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    public static String sha256Hex(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in Java", e);
        }
    }
}
