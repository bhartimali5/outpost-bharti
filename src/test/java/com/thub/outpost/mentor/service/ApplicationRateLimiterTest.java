package com.thub.outpost.mentor.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thub.outpost.common.error.TooManyRequestsException;
import com.thub.outpost.mentor.service.MentorApplicationProperties.RateLimit;
import com.thub.outpost.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The sliding window of the application rate limiter, with a clock the test moves. */
class ApplicationRateLimiterTest {

    MutableClock clock;
    ApplicationRateLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2027-01-01T10:00:00Z"), ZoneId.of("Asia/Kolkata"));
        limiter = new ApplicationRateLimiter(new MentorApplicationProperties(new RateLimit(5, Duration.ofHours(1))), clock);
    }

    private void useUp(String address, int times) {
        for (int i = 0; i < times; i++) {
            limiter.check(address);
        }
    }

    @Test
    void fiveAreAllowed_theSixthIsRefused() {
        useUp("1.1.1.1", 5);

        assertThatThrownBy(() -> limiter.check("1.1.1.1")).isInstanceOfSatisfying(TooManyRequestsException.class,
                e -> assertThat(e.getCode()).isEqualTo("RATE_LIMITED"));
    }

    @Test
    void eachAddress_hasItsOwnAllowance() {
        useUp("1.1.1.1", 5);

        assertThatCode(() -> limiter.check("2.2.2.2")).doesNotThrowAnyException();
    }

    @Test
    void retryAfter_isTheTimeUntilTheOldestAttemptLeavesTheWindow() {
        limiter.check("1.1.1.1");
        clock.advance(Duration.ofMinutes(10));
        useUp("1.1.1.1", 4);
        clock.advance(Duration.ofMinutes(20)); // 30 minutes since the first attempt

        assertThatThrownBy(() -> limiter.check("1.1.1.1")).isInstanceOfSatisfying(TooManyRequestsException.class,
                e -> assertThat(e.getRetryAfterSeconds()).isBetween(30L * 60, 30L * 60 + 2)); // about 30 minutes left
    }

    @Test
    void theWindowSlides_oneSlotOpensWhenTheOldestAttemptAgesOut() {
        limiter.check("1.1.1.1");
        clock.advance(Duration.ofMinutes(30));
        useUp("1.1.1.1", 4);
        assertThatThrownBy(() -> limiter.check("1.1.1.1")).isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofMinutes(31)); // the first attempt is now 61 minutes old, the other four are not

        assertThatCode(() -> limiter.check("1.1.1.1")).doesNotThrowAnyException(); // one slot freed
        assertThatThrownBy(() -> limiter.check("1.1.1.1")).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void afterAFullWindow_everythingIsAllowedAgain() {
        useUp("1.1.1.1", 5);

        clock.advance(Duration.ofHours(1).plusSeconds(1));

        assertThatCode(() -> useUp("1.1.1.1", 5)).doesNotThrowAnyException();
    }

    @Test
    void aRefusedAttempt_doesNotExtendTheBlock() {
        useUp("1.1.1.1", 5);
        for (int i = 0; i < 20; i++) {
            assertThatThrownBy(() -> limiter.check("1.1.1.1")).isInstanceOf(TooManyRequestsException.class);
        }

        clock.advance(Duration.ofHours(1).plusSeconds(1)); // only the 5 real attempts count

        assertThatCode(() -> limiter.check("1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void clear_forgetsEverything() {
        useUp("1.1.1.1", 5);

        limiter.clear();

        assertThatCode(() -> limiter.check("1.1.1.1")).doesNotThrowAnyException();
    }
}
