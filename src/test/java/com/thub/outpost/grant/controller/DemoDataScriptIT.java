package com.thub.outpost.grant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thub.outpost.support.AbstractIntegrationTest;
import com.thub.outpost.support.TestAuth;
import com.thub.outpost.support.TestDataCleaner;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * docs/demo-data.sql is not a migration, so nothing else would notice if a later migration broke it. This test runs
 * the script against the real schema and checks what a founder would see, so the demo data cannot rot silently.
 * The counts below are the ones promised in the script's header comment.
 */
class DemoDataScriptIT extends AbstractIntegrationTest {

    private static final String SCRIPT = "docs/demo-data.sql";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    DataSource dataSource;
    @Autowired
    TestDataCleaner cleaner;
    @Autowired
    TestAuth auth;

    String bearer;
    String adminBearer;

    @BeforeEach
    void loadTheScript() throws Exception {
        cleaner.clean("grant", "founder");
        runScript();
        bearer = auth.newFounderBearer();
        adminBearer = auth.newAdminBearer();
    }

    private void runScript() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new FileSystemResource(SCRIPT), StandardCharsets.UTF_8));
        }
    }

    // ---- the script itself -----------------------------------------------------------------------

    @Test
    void loadsTenGrants_eightVisible_oneExpired_oneDraft() {
        assertThat(count("SELECT count(*) FROM \"grant\"")).isEqualTo(10);
        assertThat(count("SELECT count(*) FROM \"grant\" WHERE published AND NOT expired")).isEqualTo(8);
        assertThat(count("SELECT count(*) FROM \"grant\" WHERE expired")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM \"grant\" WHERE NOT published")).isEqualTo(1);
    }

    @Test
    void runningItAgain_doesNotDuplicateAnything() throws Exception {
        runScript();
        runScript();

        assertThat(count("SELECT count(*) FROM \"grant\"")).isEqualTo(10);
        assertThat(count("SELECT count(*) FROM grant_stage")).isEqualTo(21);
        assertThat(count("SELECT count(*) FROM grant_sector")).isEqualTo(19);
    }

    @Test
    void everyStageAndSectorNameInTheScript_exists_soNoLinkIsSilentlySkipped() {
        // 21 stage links and 19 sector links are written in the script. A renamed seed value would lower these.
        assertThat(count("SELECT count(*) FROM grant_stage")).isEqualTo(21);
        assertThat(count("SELECT count(*) FROM grant_sector")).isEqualTo(19);
    }

    @Test
    void itDoesNotTouchOtherGrants() throws Exception {
        jdbc.update("INSERT INTO \"grant\" (name, issuing_body, issuing_body_type, type, summary, source_url) "
                + "VALUES ('Mine', 'Me', 'OTHER', 'GRANT', 's', 'https://example.org/mine')");

        runScript();

        assertThat(count("SELECT count(*) FROM \"grant\" WHERE name = 'Mine'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM \"grant\"")).isEqualTo(11);
    }

    // ---- what a founder sees ---------------------------------------------------------------------

    @Test
    void founderListing_showsEight_hidingTheDraftAndTheExpired() throws Exception {
        assertThat(total("/api/v1/grants")).isEqualTo(8);
        assertThat(total("/api/v1/grants?includeExpired=true")).isEqualTo(9); // the draft is never shown
    }

    @Test
    void everyFilterHasSomethingToShow() throws Exception {
        assertThat(total("/api/v1/grants?issuingBodyType=CENTRAL")).isEqualTo(4);
        assertThat(total("/api/v1/grants?issuingBodyType=STATE")).isEqualTo(2);
        assertThat(total("/api/v1/grants?issuingBodyType=OTHER")).isEqualTo(2);

        assertThat(total("/api/v1/grants?type=GRANT")).isEqualTo(3);
        assertThat(total("/api/v1/grants?type=SCHEME")).isEqualTo(3);
        assertThat(total("/api/v1/grants?type=SUBSIDY")).isEqualTo(1);
        assertThat(total("/api/v1/grants?type=INCENTIVE")).isEqualTo(1);

        assertThat(total("/api/v1/grants?amountBand=UNDER_10L")).isEqualTo(1);
        assertThat(total("/api/v1/grants?amountBand=10L_50L")).isEqualTo(3);
        assertThat(total("/api/v1/grants?amountBand=50L_1CR")).isEqualTo(2);
        assertThat(total("/api/v1/grants?amountBand=OVER_1CR")).isEqualTo(1);

        assertThat(total("/api/v1/grants?deadline=ROLLING")).isEqualTo(2);
        assertThat(total("/api/v1/grants?deadline=CLOSING_THIS_MONTH")).isEqualTo(1); // whatever day the build runs
        assertThat(total("/api/v1/grants?deadline=OPEN_NOW")).isEqualTo(8);
    }

    @Test
    void stageAndSectorFiltersWork_withIdsFromTheLookups() throws Exception {
        assertThat(total("/api/v1/grants?stageId=" + idOf("stage", "Idea"))).isEqualTo(3);
        assertThat(total("/api/v1/grants?stageId=" + idOf("stage", "Early revenue"))).isEqualTo(5);
        assertThat(total("/api/v1/grants?sectorId=" + idOf("sector", "DeepTech"))).isEqualTo(3);
        assertThat(total("/api/v1/grants?sectorId=" + idOf("sector", "AgriTech"))).isEqualTo(2);
    }

    @Test
    void keywordSearch_findsTheWomenFoundersGrant() throws Exception {
        assertThat(total("/api/v1/grants?q=women")).isEqualTo(1);
        assertThat(total("/api/v1/grants?q=agri")).isEqualTo(1);
        assertThat(total("/api/v1/grants?q=nothing-matches-this")).isZero();
    }

    @Test
    void cardsShowTheRupeeSign_andRollingGrantsComeLast() throws Exception {
        JsonNode page = fetch("/api/v1/grants?size=20");

        assertThat(page.get("content").findValuesAsText("amountDisplay")).contains("Up to ₹50 lakh");
        JsonNode content = page.get("content");
        assertThat(content.get(content.size() - 1).get("rolling").asBoolean()).isTrue();
        assertThat(content.get(content.size() - 2).get("rolling").asBoolean()).isTrue();
        assertThat(content.get(0).get("rolling").asBoolean()).isFalse();
    }

    @Test
    void theAdminListSeesAllTen_andTheStatusFilterSplitsThem() throws Exception {
        assertThat(total("/api/v1/admin/grants")).isEqualTo(10);
        assertThat(total("/api/v1/admin/grants?status=published")).isEqualTo(8);
        assertThat(total("/api/v1/admin/grants?status=draft")).isEqualTo(1);
        assertThat(total("/api/v1/admin/grants?status=expired")).isEqualTo(1);
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private String idOf(String table, String name) {
        return jdbc.queryForObject("SELECT id::text FROM " + table + " WHERE name = ?", String.class, name);
    }

    private JsonNode fetch(String url) throws Exception {
        String token = url.startsWith("/api/v1/admin/") ? adminBearer : bearer;
        return json.readTree(mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private int total(String url) throws Exception {
        return fetch(url).get("totalElements").asInt();
    }
}
