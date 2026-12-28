package com.thub.outpost.common.email;

/**
 * Sends an email. Code that needs to send mail depends on this interface, never on SMTP directly, so the way mail
 * leaves the system can be swapped without touching that code:
 * <ul>
 *   <li>{@link SmtpEmailSender}: real SMTP (Mailpit locally, a real provider in prod).</li>
 *   <li>FakeEmailSender (test code): keeps the messages in memory so tests can read them.</li>
 * </ul>
 */
public interface EmailSender {

    void send(EmailMessage message);
}
