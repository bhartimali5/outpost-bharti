package com.thub.outpost.founder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.thub.outpost.common.error.ConflictException;
import com.thub.outpost.founder.entity.Founder;
import com.thub.outpost.founder.entity.Role;
import com.thub.outpost.founder.repository.FounderRepository;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

/**
 * Unit tests of the error translation: which database errors become a 409 and which are left alone.
 * The repository is a mock that throws exactly what Spring would throw for a real constraint violation.
 * The same rules against a real Postgres are in FounderAccountServiceIT.
 */
@ExtendWith(MockitoExtension.class)
class FounderAccountServiceTest {

    @Mock
    FounderRepository founders;

    FounderAccountService service;

    @BeforeEach
    void setUp() {
        service = new FounderAccountService(founders);
    }

    @Test
    void returnsTheSavedFounder() {
        Founder founder = new Founder("asha@example.com", Role.FOUNDER);
        when(founders.saveAndFlush(founder)).thenReturn(founder);

        assertThat(service.create(founder)).isSameAs(founder);
    }

    @Test
    void aDuplicateEmail_becomesA409EmailTaken() {
        when(founders.saveAndFlush(any())).thenThrow(violationOf("founder_email_unique"));

        assertThatThrownBy(() -> service.create(new Founder("asha@example.com", Role.FOUNDER)))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getCode()).isEqualTo("EMAIL_TAKEN");
                });
    }

    @Test
    void anAlreadyLinkedProviderAccount_becomesA409IdentityAlreadyLinked() {
        when(founders.saveAndFlush(any())).thenThrow(violationOf("founder_identity_provider_subject_unique"));

        assertThatThrownBy(() -> service.create(new Founder("asha@example.com", Role.FOUNDER)))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("IDENTITY_ALREADY_LINKED"));
    }

    @Test
    void anyOtherConstraintViolation_isRethrownUnchanged() {
        DataIntegrityViolationException other = violationOf("founder_onboarded_profile_complete");
        when(founders.saveAndFlush(any())).thenThrow(other);

        assertThatThrownBy(() -> service.create(new Founder("asha@example.com", Role.FOUNDER))).isSameAs(other);
    }

    @Test
    void aViolationWithoutAConstraintName_isRethrownUnchanged() {
        DataIntegrityViolationException unnamed = new DataIntegrityViolationException("something else");
        when(founders.saveAndFlush(any())).thenThrow(unnamed);

        assertThatThrownBy(() -> service.create(new Founder("asha@example.com", Role.FOUNDER))).isSameAs(unnamed);
    }

    /** What Spring throws for a real violation: its own exception, caused by Hibernate's, which names the constraint. */
    private static DataIntegrityViolationException violationOf(String constraintName) {
        var hibernateError = new org.hibernate.exception.ConstraintViolationException(
                "duplicate key value violates unique constraint", new SQLException("duplicate key", "23505"),
                constraintName);
        return new DataIntegrityViolationException("could not execute statement", hibernateError);
    }
}
