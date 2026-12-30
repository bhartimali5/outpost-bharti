package com.thub.outpost.mentor.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * outpost.mentor-application.*
 *
 * @param rateLimit how many applications one client address may send in a time window
 */
@ConfigurationProperties("outpost.mentor-application")
public record MentorApplicationProperties(RateLimit rateLimit) {

    /**
     * @param max    applications allowed per window (5)
     * @param window the length of the window (1 hour)
     */
    public record RateLimit(int max, Duration window) {
    }
}
