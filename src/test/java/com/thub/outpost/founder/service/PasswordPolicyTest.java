package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.common.error.FieldIssue;
import com.thub.outpost.common.error.ValidationException;
import org.junit.jupiter.api.Test;

/** The 72-byte BCrypt limit counts bytes, not characters. */
class PasswordPolicyTest {

    @Test
    void exactly72AsciiCharacters_isFine_73IsTooLong() {
        assertThat(PasswordPolicy.isTooLong("x".repeat(72))).isFalse();
        assertThat(PasswordPolicy.isTooLong("x".repeat(73))).isTrue();
    }

    @Test
    void multiByteCharactersCountTwice() {
        assertThat(PasswordPolicy.isTooLong("é".repeat(36))).isFalse(); // 72 bytes
        assertThat(PasswordPolicy.isTooLong("é".repeat(37))).isTrue(); // 74 bytes, only 37 characters
    }

    @Test
    void requireStorable_namesTheFieldItWasGiven() {
        assertThatCode(() -> PasswordPolicy.requireStorable("correct horse battery", "newPassword"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> PasswordPolicy.requireStorable("x".repeat(73), "newPassword"))
                .isInstanceOfSatisfying(ValidationException.class,
                        e -> assertThat(e.getErrors()).extracting(FieldIssue::field).containsExactly("newPassword"));
    }
}
