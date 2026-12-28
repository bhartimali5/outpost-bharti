package com.thub.outpost.founder.service;

import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ValidationException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The password rules shared by sign-up (OP-017) and password reset (OP-019).
 *
 * The minimum (10 characters) is checked on the request DTOs with @Size. The maximum is a BYTE limit, which @Size
 * cannot express, so it is checked here: BCrypt only uses the first 72 bytes of a password, and Spring's encoder
 * refuses longer ones. "é" is 1 character but 2 bytes, so 37 of them are already too long.
 */
final class PasswordPolicy {

    static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    static boolean isTooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }

    /** @throws ValidationException (400) with a field error on {@code field} when the password is too long */
    static void requireStorable(String password, String field) {
        if (isTooLong(password)) {
            throw new ValidationException("VALIDATION_FAILED", "Validation failed",
                    List.of(new FieldIssue(field, "must be at most " + MAX_BYTES + " bytes")));
        }
    }
}
