package com.thub.outpost.challenge.job;

import com.thub.outpost.challenge.repository.ChallengeRepository;
import com.thub.outpost.common.ClockConfig;
import java.time.Clock;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hourly job: closes challenges whose deadline has passed, so a challenge closes itself without an admin clicking
 * anything (spec p.4 "A challenge closes automatically when its deadline passes").
 *
 * <ul>
 *   <li>Closes OPEN challenges with deadline &lt; today. A challenge whose deadline is today stays open all of today.</li>
 *   <li>Drafts are closed too: a deadline is a fact about the challenge, not about whether it is published.</li>
 *   <li>Idempotent: CLOSED challenges are left alone, so running it twice does no harm (the second run closes 0).</li>
 *   <li>Safe with several instances: see {@link ChallengeRepository#closeOpenWithDeadlineBefore}.</li>
 * </ul>
 *
 * <b>Why "today" depends on the time zone.</b> A deadline is a calendar date ("30 September") and the founders are in
 * India. Just after midnight in India, 00:30 on 1 October, it is still 19:00 on 30 September in UTC. A job that asked
 * the server for "today" in UTC would think it is still the 30th and leave a challenge open for another five and a
 * half hours after its deadline day ended in India. So the date is always taken in India time, from the injected
 * {@link Clock} (never LocalDate.now()), forced to the business zone with {@code withZone}: it stays right even if the
 * Clock bean were ever configured in another zone, and tests can freeze time.
 *
 * <b>The hourly schedule matters only for latency.</b> Missing a run (the app was down) loses nothing: the next run
 * closes everything overdue.
 */
@Component
public class ChallengeAutoCloseJob {

    private static final Logger log = LoggerFactory.getLogger(ChallengeAutoCloseJob.class);

    private final ChallengeRepository challenges;
    private final Clock clock;

    public ChallengeAutoCloseJob(ChallengeRepository challenges, Clock clock) {
        this.challenges = challenges;
        this.clock = clock;
    }

    /**
     * Entry point for the scheduler. The cron comes from configuration (outpost.jobs.challenge-auto-close.cron), and
     * the zone makes the schedule itself follow India time.
     */
    @Scheduled(cron = "${outpost.jobs.challenge-auto-close.cron}", zone = ClockConfig.BUSINESS_ZONE_ID)
    void runHourly() {
        closeOverdueChallenges();
    }

    /** Does the work; public so it can be called directly from tests (or by an admin action later). */
    public int closeOverdueChallenges() {
        LocalDate today = LocalDate.now(clock.withZone(ClockConfig.BUSINESS_ZONE));
        int closed = challenges.closeOpenWithDeadlineBefore(today, clock.instant());
        log.info("Challenge auto-close job: closed {} challenge(s) with a deadline before {}", closed, today);
        return closed;
    }
}
