package com.thub.outpost.common;

import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Turns on @Async: a method annotated @Async runs on a background thread, and the caller does not wait for it.
 * Used for sending email, so a slow or unreachable SMTP server does not slow down sign-up (OP-018).
 *
 * In its own config class, not on the main class, for the same reason as SchedulingConfig.
 */
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    /** Bean name for @Async(AsyncConfig.MAIL_EXECUTOR). */
    public static final String MAIL_EXECUTOR = "mailExecutor";

    private static final Logger log = LoggerFactory.getLogger(AsyncConfig.class);

    /**
     * A small, bounded pool for email: 2 threads, up to 4 when busy, and at most 500 waiting messages. A bounded
     * queue means a flood of sign-ups cannot use up all memory. Threads are named "mail-1", "mail-2", ... in logs.
     * On shutdown, queued emails get up to 10 seconds to finish instead of being dropped.
     */
    @Bean(name = MAIL_EXECUTOR)
    public ThreadPoolTaskExecutor mailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("mail-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    /** The default executor for any @Async without a name. */
    @Override
    public Executor getAsyncExecutor() {
        return mailExecutor();
    }

    /** An exception in a void @Async method has no caller to go to; without this it would vanish silently. */
    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (error, method, params) -> log.error("Background task {} failed", method.getName(), error);
    }
}
