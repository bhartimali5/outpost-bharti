package com.thub.outpost.founder.controller;

import static com.thub.outpost.support.FounderBuilder.aFounder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.founder.entity.IdentityProvider;
import com.thub.outpost.founder.repository.FounderRepository;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * OP-019 end to end with FakeEmailSender and a real Postgres.
 * The story's test: forgot, email captured, reset works, old password fails and new works, the token cannot be
 * reused, and an unknown email still gets 200 and is sent nothing.
 */
class PasswordResetIT extends AbstractIntegrationTest {

    private static final String OLD_PASSWORD = "correct horse battery";
    private static final String NEW_PASSWORD = "a brand new passphrase";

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
    @Autowired
    FounderRepository founders;
    @Autowired
    PasswordEncoder passwordEncoder;

    String email;

    @BeforeEach
    void setUp() {
        cleaner.clean("founder"); // CASCADE: all token tables too
        mail.clear();
        email = "reset-" + UUID.randomUUID() + "@example.com";
    }

    // ---- the story's flow ------------------------------------------------------------------------

    @Test
    void forgot_reset_oldPasswordFails_newWorks_tokenCannotBeReused() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);

        forgot(email).andExpect(status().isOk());
        List<SentEmail> emails = mail.sentTo(email);
        assertThat(emails).hasSize(1);
        String token = emails.get(0).token();

        reset(token, NEW_PASSWORD).andExpect(status().isOk());

        login(OLD_PASSWORD).andExpect(status().isUnauthorized());
        login(NEW_PASSWORD).andExpect(status().isOk());
        reset(token, "yet another passphrase").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void forgot_forAnUnknownEmail_is200_andSendsNothing_justLikeAKnownOne() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);

        String known = forgot(email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String unknown = forgot("nobody@example.com").andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();

        assertThat(mail.sentTo("nobody@example.com")).isEmpty();
        assertThat(unknown).isEqualTo(known).isEmpty();
    }

    // ---- the email and the token -----------------------------------------------------------------

    @Test
    void theEmail_linksToTheResetPage_andTheTokenIsStoredHashed_validForOneHour() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);

        forgot(email);

        SentEmail sent = mail.sentTo(email).get(0);
        assertThat(sent.message().subject()).isEqualTo("Reset your Outpost password");
        assertThat(sent.message().body())
                .contains("http://localhost:3000/reset-password?token=" + sent.token())
                .contains("expires in 60 minutes");
        assertThat(sent.threadName()).startsWith("mail-");
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT token_hash, EXTRACT(EPOCH FROM expires_at - created_at) AS ttl_seconds FROM password_reset_token");
        assertThat(row.get("token_hash")).isEqualTo(OpaqueTokens.sha256Hex(sent.token())).isNotEqualTo(sent.token());
        assertThat(((Number) row.get("ttl_seconds")).doubleValue())
                .isCloseTo(3600, org.assertj.core.data.Offset.offset(5.0));
    }

    @Test
    void anExpiredToken_is400_andThePasswordStaysTheSame() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);
        forgot(email);
        String token = mail.sentTo(email).get(0).token();
        jdbc.update("UPDATE password_reset_token SET expires_at = now() - interval '1 second'");

        reset(token, NEW_PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

        login(OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void aVerificationToken_cannotResetAPassword() throws Exception {
        // Why the tables are separate: a sign-up hands out a verification token to anyone who signs up.
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", OLD_PASSWORD))))
                .andExpect(status().isCreated());
        String verificationToken = mail.sentTo(email).get(0).token();

        reset(verificationToken, NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void anUnknownToken_is400_andABlankOne_isAValidationError() throws Exception {
        reset("made-up-token", NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        reset(" ", NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void usingTheNewestLink_makesOlderLinksStopWorking() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);
        forgot(email);
        backdateResetTokens();
        forgot(email);
        List<SentEmail> emails = mail.sentTo(email);

        reset(emails.get(1).token(), NEW_PASSWORD).andExpect(status().isOk());

        reset(emails.get(0).token(), "yet another passphrase").andExpect(status().isBadRequest());
    }

    // ---- the new password ------------------------------------------------------------------------

    @Test
    void aTooShortNewPassword_is400_andDoesNotUseUpTheLink() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);
        forgot(email);
        String token = mail.sentTo(email).get(0).token();

        reset(token, "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'newPassword')]").isNotEmpty());

        reset(token, NEW_PASSWORD).andExpect(status().isOk()); // the link still works
    }

    @Test
    void aNewPasswordOver72Bytes_is400_andDoesNotUseUpTheLink() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);
        forgot(email);
        String token = mail.sentTo(email).get(0).token();

        reset(token, "x".repeat(73)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'newPassword')]").isNotEmpty());

        reset(token, NEW_PASSWORD).andExpect(status().isOk());
    }

    // ---- sessions --------------------------------------------------------------------------------

    @Test
    void aReset_endsEverySession() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);
        String phone = json.readTree(login(OLD_PASSWORD).andReturn().getResponse().getContentAsString())
                .get("refreshToken").asText();
        String laptop = json.readTree(login(OLD_PASSWORD).andReturn().getResponse().getContentAsString())
                .get("refreshToken").asText();
        forgot(email);

        reset(mail.sentTo(email).get(0).token(), NEW_PASSWORD).andExpect(status().isOk());

        refresh(phone).andExpect(status().isUnauthorized());
        refresh(laptop).andExpect(status().isUnauthorized());
    }

    // ---- founders without a password, or not yet verified ----------------------------------------

    @Test
    void aGoogleOnlyFounder_canSetAPassword_andThatAddsEmailLogin() throws Exception {
        founders.save(aFounder().withEmail(email).verified().withIdentity(IdentityProvider.GOOGLE, "google-sub").build());
        login(NEW_PASSWORD).andExpect(status().isUnauthorized()); // no password yet

        forgot(email).andExpect(status().isOk());
        reset(mail.sentTo(email).get(0).token(), NEW_PASSWORD).andExpect(status().isOk());

        login(NEW_PASSWORD).andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT provider FROM founder_identity ORDER BY provider", String.class))
                .containsExactly("EMAIL", "GOOGLE");
    }

    @Test
    void aFounderWhoAlreadyHasEmailLogin_doesNotGetASecondEmailIdentity() throws Exception {
        founders.save(aFounder().withEmail(email).verified().withPasswordHash(passwordEncoder.encode(OLD_PASSWORD))
                .withIdentity(IdentityProvider.EMAIL, email).build());
        forgot(email);

        reset(mail.sentTo(email).get(0).token(), NEW_PASSWORD).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM founder_identity", Integer.class)).isEqualTo(1);
    }

    @Test
    void resettingAlsoVerifiesTheEmail_becauseOpeningTheLinkProvesOwnership() throws Exception {
        founders.save(aFounder().withEmail(email).withPasswordHash(passwordEncoder.encode(OLD_PASSWORD)).build());
        login(OLD_PASSWORD).andExpect(status().isForbidden()); // EMAIL_NOT_VERIFIED

        forgot(email);
        reset(mail.sentTo(email).get(0).token(), NEW_PASSWORD).andExpect(status().isOk());

        login(NEW_PASSWORD).andExpect(status().isOk());
    }

    // ---- rate limit ------------------------------------------------------------------------------

    @Test
    void atMostOneResetEmailPerMinute_perAccount() throws Exception {
        verifiedFounderWithPassword(OLD_PASSWORD);

        forgot(email).andExpect(status().isOk());
        forgot(email.toUpperCase()).andExpect(status().isOk());
        assertThat(mail.sentTo(email)).hasSize(1);

        backdateResetTokens(); // as if two minutes had passed
        forgot(email).andExpect(status().isOk());
        assertThat(mail.sentTo(email)).hasSize(2);
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private void verifiedFounderWithPassword(String password) {
        founders.save(aFounder().withEmail(email).verified().withPasswordHash(passwordEncoder.encode(password))
                .withIdentity(IdentityProvider.EMAIL, email).build());
    }

    private ResultActions forgot(String address) throws Exception {
        return post("/api/v1/auth/forgot-password", Map.of("email", address));
    }

    private ResultActions reset(String token, String newPassword) throws Exception {
        return post("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", newPassword));
    }

    private ResultActions login(String password) throws Exception {
        return post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return post("/api/v1/auth/refresh", Map.of("refreshToken", refreshToken));
    }

    private ResultActions post(String url, Map<String, String> body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(url).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private void backdateResetTokens() {
        jdbc.update("UPDATE password_reset_token SET created_at = created_at - interval '2 minutes'");
    }
}
