package com.thub.outpost.challenge.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thub.outpost.challenge.repository.ChallengeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** What "today" the job uses. No Spring, no database: the repository is a mock and time is frozen. */
@ExtendWith(MockitoExtension.class)
class ChallengeAutoCloseJobTest {

    /** 2026-10-01 00:30 in India is 2026-09-30 19:00 in UTC. */
    private static final Instant JUST_AFTER_MIDNIGHT_IN_INDIA = Instant.parse("2026-09-30T19:00:00Z");

    @Mock
    ChallengeRepository challenges;

    private LocalDate dateTheJobUsesFor(Clock clock) {
        when(challenges.closeOpenWithDeadlineBefore(any(), any())).thenReturn(3);

        int closed = new ChallengeAutoCloseJob(challenges, clock).closeOverdueChallenges();

        assertThat(closed).isEqualTo(3);
        ArgumentCaptor<LocalDate> today = ArgumentCaptor.forClass(LocalDate.class);
        verify(challenges).closeOpenWithDeadlineBefore(today.capture(), any());
        return today.getValue();
    }

    @Test
    void justAfterMidnightInIndia_todayIsTheNewDay_soADeadlineOfYesterdayIsOverdue() {
        Clock clock = Clock.fixed(JUST_AFTER_MIDNIGHT_IN_INDIA, ZoneId.of("Asia/Kolkata"));

        // The repository closes deadline < today: with today = 2026-10-01 that closes 2026-09-30 and keeps 2026-10-01.
        assertThat(dateTheJobUsesFor(clock)).isEqualTo(LocalDate.of(2026, 10, 1));
    }

    @Test
    void evenWhenTheClockIsInUtc_theBusinessDateIsStillTheIndiaDate() {
        Clock utcClock = Clock.fixed(JUST_AFTER_MIDNIGHT_IN_INDIA, ZoneOffset.UTC);
        assertThat(LocalDate.now(utcClock)).isEqualTo(LocalDate.of(2026, 9, 30)); // the trap: a naive "today"

        assertThat(dateTheJobUsesFor(utcClock)).isEqualTo(LocalDate.of(2026, 10, 1));
    }

    @Test
    void justBeforeMidnightInIndia_todayIsStillTheOldDay() {
        Clock clock = Clock.fixed(Instant.parse("2026-09-30T18:29:00Z"), ZoneId.of("Asia/Kolkata")); // 23:59 IST

        assertThat(dateTheJobUsesFor(clock)).isEqualTo(LocalDate.of(2026, 9, 30));
    }

    @Test
    void theUpdatedAtTimestamp_isTheClocksInstant() {
        Clock clock = Clock.fixed(JUST_AFTER_MIDNIGHT_IN_INDIA, ZoneId.of("Asia/Kolkata"));
        when(challenges.closeOpenWithDeadlineBefore(any(), any())).thenReturn(0);

        new ChallengeAutoCloseJob(challenges, clock).closeOverdueChallenges();

        verify(challenges).closeOpenWithDeadlineBefore(LocalDate.of(2026, 10, 1), JUST_AFTER_MIDNIGHT_IN_INDIA);
    }
}
