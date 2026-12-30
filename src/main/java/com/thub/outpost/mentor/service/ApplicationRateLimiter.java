package com.thub.outpost.mentor.service;

import com.thub.outpost.common.error.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * "At most 5 applications per hour per client address" for the public mentor form (OP-040).
 *
 * A sliding window: each address keeps the times of its recent applications, and a new one is allowed when fewer than
 * {@code max} of them are younger than the window. The oldest one then decides when the next is possible, which is
 * what Retry-After tells the client.
 *
 * <b>What this is, and what production should use.</b> The state is in this application's memory. That is enough for
 * a single instance and a small public form, but: it is lost on restart, and with N instances the real limit is N times
 * higher because each keeps its own counts. In production use a shared store (for example Redis with a library such as
 * Bucket4j) or put the limit at the edge (API gateway, load balancer or WAF), which also protects every other endpoint.
 * Behind a reverse proxy the address Spring sees is the proxy's unless forwarded headers are configured and trusted
 * (server.forward-headers-strategy): without that, all clients would share one address.
 *
 * Memory: an address whose applications have all aged out is removed, so the map does not grow without bound.
 */
@Component
public class ApplicationRateLimiter {

    /** Above this many addresses, expired ones are swept out on the next call. */
    private static final int SWEEP_THRESHOLD = 10_000;

    private final int max;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> recent = new ConcurrentHashMap<>();

    public ApplicationRateLimiter(MentorApplicationProperties properties, Clock clock) {
        this.max = properties.rateLimit().max();
        this.window = properties.rateLimit().window();
        this.clock = clock;
    }

    /**
     * Records one attempt from this address, or refuses it.
     *
     * @throws TooManyRequestsException (429) RATE_LIMITED, with the seconds until the oldest attempt leaves the window
     */
    public void check(String address) {
        Instant now = clock.instant();
        if (recent.size() > SWEEP_THRESHOLD) {
            sweep(now);
        }
        Deque<Instant> attempts = recent.computeIfAbsent(address, key -> new ArrayDeque<>());
        synchronized (attempts) {
            Instant cutoff = now.minus(window);
            while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(cutoff)) {
                attempts.pollFirst();
            }
            if (attempts.size() >= max) {
                long wait = Math.max(1, Duration.between(now, attempts.peekFirst().plus(window)).toSeconds() + 1);
                throw new TooManyRequestsException("RATE_LIMITED",
                        "Too many applications from this address. Try again later", wait);
            }
            attempts.addLast(now);
        }
    }

    /** Forgets everything. For tests, which share one application context. */
    public void clear() {
        recent.clear();
    }

    private void sweep(Instant now) {
        Instant cutoff = now.minus(window);
        recent.entrySet().removeIf(entry -> {
            synchronized (entry.getValue()) {
                return entry.getValue().isEmpty() || !entry.getValue().peekLast().isAfter(cutoff);
            }
        });
    }
}
