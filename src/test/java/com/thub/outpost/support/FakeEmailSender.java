package com.thub.outpost.support;

import com.thub.outpost.common.AsyncConfig;
import com.thub.outpost.common.email.EmailMessage;
import com.thub.outpost.common.email.EmailSender;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * The EmailSender used in tests: nothing leaves the machine, every message is kept so a test can read it.
 * (The test profile sets no spring.mail.host, so SmtpEmailSender does not exist there; @Primary makes this the one
 * injected regardless.)
 *
 * Emails are sent on the background mail executor, so reading them right after a request could race the mail
 * thread. Every read waits first until the executor has finished all the tasks it was given. Those tasks are queued
 * at commit, before the HTTP response returns, so after a MockMvc call the wait is exact; no guessed sleeps.
 */
@Component
@Primary
public class FakeEmailSender implements EmailSender {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    private final List<SentEmail> sent = new CopyOnWriteArrayList<>();
    private final ThreadPoolTaskExecutor mailExecutor;

    public FakeEmailSender(@Qualifier(AsyncConfig.MAIL_EXECUTOR) ThreadPoolTaskExecutor mailExecutor) {
        this.mailExecutor = mailExecutor;
    }

    @Override
    public void send(EmailMessage message) {
        sent.add(new SentEmail(message, Thread.currentThread().getName()));
    }

    /** Every email sent to this address so far (case-insensitive), after the background sends have finished. */
    public List<SentEmail> sentTo(String address) {
        awaitBackgroundSends();
        return sent.stream().filter(email -> email.message().to().equalsIgnoreCase(address.trim())).toList();
    }

    /** Forgets every email, after letting earlier tests' background sends finish (so none arrive late). */
    public void clear() {
        awaitBackgroundSends();
        sent.clear();
    }

    private void awaitBackgroundSends() {
        ThreadPoolExecutor pool = mailExecutor.getThreadPoolExecutor();
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        // taskCount = every task ever submitted; completedTaskCount = those finished. Equal means nothing pending.
        while (pool.getCompletedTaskCount() < pool.getTaskCount()) {
            if (Instant.now().isAfter(deadline)) {
                throw new AssertionError("Background email sends did not finish within 5 seconds");
            }
            Thread.onSpinWait();
        }
    }

    /** A captured email, and the name of the thread that sent it (to prove it was sent in the background). */
    public record SentEmail(EmailMessage message, String threadName) {

        /** The raw token from the link in the body. */
        public String token() {
            Matcher matcher = TOKEN.matcher(message.body());
            if (!matcher.find()) {
                throw new AssertionError("No token link in email body:\n" + message.body());
            }
            return matcher.group(1);
        }

        public boolean bodyContains(String text) {
            return message.body().toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT));
        }

        public String subject() {
            return message.subject();
        }

        public String body() {
            return message.body();
        }
    }

    /** All messages sent so far, after background sends have finished. */
    public List<SentEmail> allMessages() {
        awaitBackgroundSends();
        return List.copyOf(sent);
    }
}
