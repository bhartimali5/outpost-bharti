package com.thub.outpost.challenge.job;

import static com.thub.outpost.support.ChallengeBuilder.aChallenge;
import static org.assertj.core.api.Assertions.assertThat;

import com.thub.outpost.challenge.entity.Challenge;
import com.thub.outpost.challenge.entity.ChallengeStatus;
import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.lookup.entity.Sector;
import com.thub.outpost.lookup.repository.SectorRepository;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestDataCleaner;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * OP-034: the auto-close job against a real Postgres. The job is built with a FIXED clock (the application's own job
 * bean has its schedule switched off in the test profile): 2026-10-01 00:30 in India.
 */
class ChallengeAutoCloseIT extends AbstractIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-09-30T19:00:00Z"); // 2026-10-01 00:30 IST
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Asia/Kolkata"));
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 1);

    @Autowired
    ChallengeRepository challenges;
    @Autowired
    SectorRepository sectors;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TransactionTemplate tx;

    ChallengeAutoCloseJob job;
    Sector sector;

    @BeforeEach
    void setUp() {
        cleaner.clean("corporate_challenge");
        sector = sectors.findByActiveTrueOrderBySortOrderAscNameAsc().get(0);
        job = new ChallengeAutoCloseJob(challenges, CLOCK);
    }

    private Challenge save(Challenge challenge) {
        return challenges.saveAndFlush(challenge);
    }

    private ChallengeStatus statusOf(Challenge challenge) {
        return ChallengeStatus.valueOf(jdbc.queryForObject("SELECT status FROM corporate_challenge WHERE id = ?",
                String.class, challenge.getId()));
    }

    private Timestamp updatedAtOf(Challenge challenge) {
        return jdbc.queryForObject("SELECT updated_at FROM corporate_challenge WHERE id = ?", Timestamp.class,
                challenge.getId());
    }

    @Test
    void closesAnOpenChallengeWhoseDeadlineWasYesterday_andLeavesTodayAndLaterOpen() {
        Challenge yesterday = save(aChallenge(sector).withDeadline(LocalDate.of(2026, 9, 30)).published().build());
        Challenge today = save(aChallenge(sector).withDeadline(TODAY).published().build());
        Challenge tomorrow = save(aChallenge(sector).withDeadline(TODAY.plusDays(1)).published().build());

        assertThat(job.closeOverdueChallenges()).isEqualTo(1);

        assertThat(statusOf(yesterday)).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(statusOf(today)).isEqualTo(ChallengeStatus.OPEN); // the deadline day itself stays open
        assertThat(statusOf(tomorrow)).isEqualTo(ChallengeStatus.OPEN);
    }

    @Test
    void closesEveryOverdueChallenge_publishedOrDraft_andLeavesTheirOtherFieldsAlone() {
        Challenge live = save(aChallenge(sector).titled("Live").withDeadline(TODAY.minusDays(40)).published().build());
        Challenge draft = save(aChallenge(sector).titled("Draft").withDeadline(TODAY.minusDays(1)).build());

        assertThat(job.closeOverdueChallenges()).isEqualTo(2);

        assertThat(statusOf(live)).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(statusOf(draft)).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(jdbc.queryForObject("SELECT published FROM corporate_challenge WHERE id = ?", Boolean.class,
                live.getId())).isTrue();
        assertThat(jdbc.queryForObject("SELECT published FROM corporate_challenge WHERE id = ?", Boolean.class,
                draft.getId())).isFalse();
        assertThat(jdbc.queryForObject("SELECT title FROM corporate_challenge WHERE id = ?", String.class,
                live.getId())).isEqualTo("Live");
    }

    @Test
    void isIdempotent_theSecondRunClosesNothing_andAnAlreadyClosedChallengeIsNotTouched() {
        Challenge alreadyClosed = save(aChallenge(sector).withDeadline(TODAY.minusDays(5)).closed().build());
        Challenge overdue = save(aChallenge(sector).withDeadline(TODAY.minusDays(1)).build());
        Timestamp untouched = updatedAtOf(alreadyClosed);

        assertThat(job.closeOverdueChallenges()).isEqualTo(1);
        assertThat(job.closeOverdueChallenges()).isZero();

        assertThat(statusOf(overdue)).isEqualTo(ChallengeStatus.CLOSED);
        assertThat(updatedAtOf(alreadyClosed)).isEqualTo(untouched);
    }

    @Test
    void setsUpdatedAtOnTheRowsItCloses() {
        Challenge overdue = save(aChallenge(sector).withDeadline(TODAY.minusDays(1)).build());

        job.closeOverdueChallenges();

        assertThat(updatedAtOf(overdue).toInstant()).isEqualTo(NOW);
    }

    @Test
    void doesNothingWhenNothingIsOverdue() {
        save(aChallenge(sector).withDeadline(TODAY).build());

        assertThat(job.closeOverdueChallenges()).isZero();
    }

    // ---- several instances -----------------------------------------------------------------------

    @Test
    void twoInstancesRunningTogether_closeEachChallengeExactlyOnce() throws Exception {
        List<Challenge> overdue = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            overdue.add(save(aChallenge(sector).withDeadline(TODAY.minusDays(1 + i)).build()));
        }
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> runs = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                runs.add(pool.submit(() -> {
                    start.await();
                    return new ChallengeAutoCloseJob(challenges, CLOCK).closeOverdueChallenges();
                }));
            }
            start.countDown();
            int total = runs.get(0).get(30, TimeUnit.SECONDS) + runs.get(1).get(30, TimeUnit.SECONDS);

            assertThat(total).isEqualTo(40); // 40 closings in all: no row was closed twice
            overdue.forEach(c -> assertThat(statusOf(c)).isEqualTo(ChallengeStatus.CLOSED));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aRowThatAnotherTransactionHasLocked_isSkipped_notWaitedFor_andClosedOnTheNextRun() throws Exception {
        Challenge locked = save(aChallenge(sector).withDeadline(TODAY.minusDays(2)).build());
        Challenge free = save(aChallenge(sector).withDeadline(TODAY.minusDays(1)).build());
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            int closedWhileLocked = tx.execute(status -> {
                // This transaction holds the lock on one row, like another instance in the middle of closing it.
                jdbc.queryForList("SELECT id FROM corporate_challenge WHERE id = ? FOR UPDATE", locked.getId());
                try {
                    // The job runs on another thread and connection. It must come back at once, not wait for the lock.
                    return pool.submit(() -> new ChallengeAutoCloseJob(challenges, CLOCK).closeOverdueChallenges())
                            .get(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException("the job waited for a locked row instead of skipping it", e);
                }
            });

            assertThat(closedWhileLocked).isEqualTo(1);
            assertThat(statusOf(free)).isEqualTo(ChallengeStatus.CLOSED);
            assertThat(statusOf(locked)).isEqualTo(ChallengeStatus.OPEN); // skipped this time

            assertThat(job.closeOverdueChallenges()).isEqualTo(1); // lock released: the next run closes it
            assertThat(statusOf(locked)).isEqualTo(ChallengeStatus.CLOSED);
        } finally {
            pool.shutdownNow();
        }
    }
}
