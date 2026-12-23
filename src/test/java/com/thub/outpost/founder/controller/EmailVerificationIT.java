package com.thub.outpost.founder.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.security.OpaqueTokens;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.FakeEmailSender;
import com.thub.outpost.support.FakeEmailSender.SentEmail;
import com.thub.outpost.support.TestDataCleaner;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * OP-018 end to end with FakeEmailSender: sign-up sends one email with a token, the token verifies once, expired
 * and reused tokens are rejected, and resend never reveals whether an email has an account.
 */
class EmailVerificationIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    FakeEmailSender mail;

    String email;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder"); // CASCADE: tokens too
        mail.clear();
        email = "verify-" + UUID.randomUUID() + "@example.com";
    }

    // ---- the email sent at sign-up ---------------------------------------------------------------

    @Test
    void signup_sendsExactlyOneEmail_withALinkCarryingAToken() throws Exception {
        signup(email).andExpect(status().isCreated());

        List<SentEmail> emails = mail.sentTo(email);
        assertThat(emails).hasSize(1);
        SentEmail sent = emails.get(0);
        assertThat(sent.message().subject()).isEqualTo("Confirm your email for Outpost");
        assertThat(sent.message().body())
                .contains("http://localhost:3000/verify-email?token=" + sent.token())
                .contains("expires in 24 hours");
    }

    @Test
    void theEmailIsSentInTheBackground_onAMailThread() throws Exception {
        signup(email);

        assertThat(mail.sentTo(email).get(0).threadName()).startsWith("mail-");
    }

    @Test
    void theTokenIsStoredOnlyAsAHash_validFor24Hours() throws Exception {
        signup(email);
        String raw = mail.sentTo(email).get(0).token();

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT token_hash, used_at, EXTRACT(EPOCH FROM expires_at - created_at) AS ttl_seconds
                FROM verification_token""");
        assertThat(row.get("token_hash")).isEqualTo(OpaqueTokens.sha256Hex(raw)).isNotEqualTo(raw);
        assertThat(row.get("used_at")).isNull();
        assertThat(((Number) row.get("ttl_seconds")).doubleValue())
                .isCloseTo(24 * 3600, org.assertj.core.data.Offset.offset(5.0));
    }

    @Test
    void aFailedSignup_sendsNoEmail() throws Exception {
        signup(email).andExpect(status().isCreated());
        signup(email).andExpect(status().isConflict());

        assertThat(mail.sentTo(email)).hasSize(1);
    }

    // ---- verify ----------------------------------------------------------------------------------

    @Test
    void verify_marksTheFounderVerified_andLoginWorks() throws Exception {
        signup(email);
        login().andExpect(status().isForbidden()); // not yet

        verify(mail.sentTo(email).get(0).token()).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT email_verified FROM founder", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT used_at IS NOT NULL FROM verification_token", Boolean.class)).isTrue();
        login().andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void verify_succeedsOnlyOnce() throws Exception {
        signup(email);
        String token = mail.sentTo(email).get(0).token();
        verify(token).andExpect(status().isNoContent());

        verify(token).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void verify_withAnExpiredToken_is400_andTheFounderStaysUnverified() throws Exception {
        signup(email);
        String token = mail.sentTo(email).get(0).token();
        jdbc.update("UPDATE verification_token SET expires_at = now() - interval '1 second'");

        verify(token).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        assertThat(jdbc.queryForObject("SELECT email_verified FROM founder", Boolean.class)).isFalse();
    }

    @Test
    void verify_withAnUnknownToken_is400TokenInvalid() throws Exception {
        verify("made-up-token").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void verify_withABlankToken_is400ValidationFailed() throws Exception {
        verify(" ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void afterVerifying_theFoundersOtherLinksStopWorking() throws Exception {
        signup(email);
        String first = mail.sentTo(email).get(0).token();
        backdateTokens();
        resend(email).andExpect(status().isOk());
        String second = mail.sentTo(email).get(1).token();

        verify(second).andExpect(status().isNoContent());

        verify(first).andExpect(status().isBadRequest());
    }

    // ---- resend ----------------------------------------------------------------------------------

    @Test
    void resend_forAnUnknownEmail_is200_andSendsNothing() throws Exception {
        resend("nobody@example.com").andExpect(status().isOk());

        assertThat(mail.sentTo("nobody@example.com")).isEmpty();
    }

    @Test
    void resend_forAVerifiedAccount_is200_andSendsNothing() throws Exception {
        signup(email);
        verify(mail.sentTo(email).get(0).token());
        backdateTokens();

        resend(email).andExpect(status().isOk());

        assertThat(mail.sentTo(email)).hasSize(1); // only the sign-up email
    }

    @Test
    void resend_withinAMinuteOfTheLastEmail_sendsNothing_butAfterwardsSendsANewToken() throws Exception {
        signup(email);

        resend(email).andExpect(status().isOk());
        assertThat(mail.sentTo(email)).hasSize(1); // rate-limited: the sign-up email was just sent

        backdateTokens(); // as if two minutes had passed
        resend(email.toUpperCase()).andExpect(status().isOk()); // the address is normalized

        List<SentEmail> emails = mail.sentTo(email);
        assertThat(emails).hasSize(2);
        assertThat(emails.get(1).token()).isNotEqualTo(emails.get(0).token());
    }

    @Test
    void resend_answersTheSameForEveryAddress() throws Exception {
        signup(email);
        backdateTokens();

        String known = resend(email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String unknown = resend("nobody@example.com").andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        String notAnEmail = resend("not an email").andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();

        assertThat(known).isEqualTo(unknown).isEqualTo(notAnEmail).isEmpty();
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private ResultActions signup(String address) throws Exception {
        return post("/api/v1/auth/signup", Map.of("email", address, "password", PASSWORD));
    }

    private ResultActions login() throws Exception {
        return post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD));
    }

    private ResultActions verify(String token) throws Exception {
        return post("/api/v1/auth/verify", Map.of("token", token));
    }

    private ResultActions resend(String address) throws Exception {
        return post("/api/v1/auth/resend-verification", Map.of("email", address));
    }

    private ResultActions post(String url, Map<String, String> body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    /** Moves every token's creation two minutes into the past, so the one-per-minute rate limit no longer applies. */
    private void backdateTokens() {
        jdbc.update("UPDATE verification_token SET created_at = created_at - interval '2 minutes'");
    }
}
