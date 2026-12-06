package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryMetadataPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Purpose:
 * Runs discovery against the Flyway-migrated database, with GitHub stubbed on the client spy and no Azure
 * connection: a sync writes NEW finds with their default category, a second sync refreshes the provider columns but
 * never the reviewer's and counts a repository it no longer sees as missing, a failed sync keeps the finds and stores
 * the error code, and a claim older than 15 minutes is taken over. A review hands out keys only on IN_SCOPE, keeps
 * them when a find goes back to NEW, refuses an incomplete review whole, refuses a retired or linked parent, and
 * refuses to ignore an asset that risks link to.
 *
 * Bigger picture:
 * Risks and controls attach only to inventory assets, so a NEW, LINKED or IGNORED find is refused as their link. A
 * discovered asset cannot be deleted, and deleting an asset sets its parts back to NEW.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceDiscoveryControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the manual sync.
    private static final String SYNC = "/kazan/compliance/discovery/sync";

    // Endpoint of the sync state of the sources.
    private static final String SOURCES = "/kazan/compliance/discovery/sources";

    // Endpoint of the bulk review.
    private static final String REVIEW = "/kazan/compliance/assets/review";

    // GitHub account ID of the stubbed repositories' owner.
    private static final long OWNER_ID = 9001L;

    @Autowired
    private GithubClient githubClient;

    private static GithubRepositoryMetadataPayload repository(long id, String name, boolean archived) {
        return new GithubRepositoryMetadataPayload(id, "korurlabs/" + name, true, archived, List.of("prod"),
                OWNER_ID, "korurlabs", "Organization");
    }

    private void stubGithub(Tenant tenant, List<GithubRepositoryMetadataPayload> repositories) {
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(repositories).when(githubClient).listRepositoryMetadata();
    }

    private void syncNow(Tenant tenant) throws Exception {
        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null)).andExpect(status().isOk());
    }

    private String findId(Tenant tenant, String externalId) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kazan.compliance_assets WHERE organization_id = ? "
                + "AND external_id = ? AND resource_type = 'GITHUB_REPOSITORY'", String.class,
                tenant.organization().getId(), externalId);
    }

    private MvcResult review(Tenant tenant, String body) throws Exception {
        return mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()), body)).andReturn();
    }

    private static String inScope(String... ids) {
        return "{\"assetIds\":[\"" + String.join("\",\"", ids) + "\"],\"discoveryStatus\":\"IN_SCOPE\","
                + "\"ownerRole\":\"Kalseer Lead Engineer\",\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\","
                + "\"availability\":\"MEDIUM\"}";
    }

    @Test
    void syncNow_writesNewFindsAndReportsTheSource() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "legacy", true)));

        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].source").value("GITHUB"))
                .andExpect(jsonPath("$.data[0].newCount").value(3))
                .andExpect(jsonPath("$.data[0].missingCount").value(0))
                .andExpect(jsonPath("$.data[0].running").value(false));

        UUID organizationId = tenant.organization().getId();
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                + "AND discovery_status = 'NEW' AND key IS NULL AND location = 'GitHub'", organizationId))
                .isEqualTo(3);
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                + "AND resource_type = 'GITHUB_ORGANIZATION' AND category = 'THIRD_PARTY_SERVICE' "
                + "AND name = 'korurlabs'", organizationId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                + "AND external_id = '102' AND category = 'SOFTWARE' AND detail = 'private · archived' "
                + "AND tags = '{\"prod\": \"\"}'::jsonb", organizationId)).isEqualTo(1);
    }

    @Test
    void secondSync_refreshesProviderColumnsKeepsReviewerColumnsAndCountsMissing() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "legacy", false)));
        syncNow(tenant);
        jdbcTemplate.update("UPDATE kazan.compliance_assets SET name = 'Oba backend', location = 'GitHub EU' "
                + "WHERE organization_id = ? AND external_id = '101'", tenant.organization().getId());

        stubGithub(tenant, List.of(repository(101, "oba-renamed", true)));
        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].newCount").value(3))
                .andExpect(jsonPath("$.data[0].missingCount").value(1));

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                + "AND external_id = '101' AND name = 'Oba backend' AND location = 'GitHub EU' "
                + "AND resource_name = 'korurlabs/oba-renamed' AND detail = 'private · archived'",
                tenant.organization().getId())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ?",
                tenant.organization().getId())).isEqualTo(3);
    }

    @Test
    void failedSync_keepsTheFindsAndStoresTheErrorCode() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false)));
        syncNow(tenant);
        doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_REPOSITORY_LIST_TRUNCATED))
                .when(githubClient).listRepositoryMetadata();

        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].lastError").value("GHB_UPS_004"))
                .andExpect(jsonPath("$.data[0].missingCount").value(0))
                .andExpect(jsonPath("$.data[0].newCount").value(2));
    }

    @Test
    void syncNow_whileTheOnlySourceRuns_isAConflict() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of());
        jdbcTemplate.update("INSERT INTO kazan.compliance_discovery_sources (organization_id, source, running_since) "
                + "VALUES (?, 'GITHUB', now())", tenant.organization().getId());

        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_029"));
    }

    @Test
    void listSources_member_seesTheSourceAndMayNotSyncOrReview() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of());

        mockMvc.perform(in(tenant, get(SOURCES), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].source").value("GITHUB"))
                .andExpect(jsonPath("$.data[0].lastRunAt").doesNotExist());
        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.member().getUser()),
                        inScope(UUID.randomUUID().toString())))
                .andExpect(status().isForbidden());
    }

    @Test
    void reviewInScope_handsOutKeysOnceAndKeepsThemThroughNew() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "legacy", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");
        String legacy = findId(tenant, "102");

        MvcResult first = review(tenant, inScope(oba, legacy));
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        List<String> keys = com.jayway.jsonpath.JsonPath.read(first.getResponse().getContentAsString(),
                "$.data[*].key");
        assertThat(keys).containsExactlyInAnyOrder("KAST-01", "KAST-02");
        assertThat(read(first, "$.data[0].criticality")).isEqualTo("HIGH");
        assertThat(read(first, "$.data[0].reviewedById")).isEqualTo(tenant.admin().getUser().getId().toString());

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + oba + "\"],\"discoveryStatus\":\"NEW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].discoveryStatus").value("NEW"))
                .andExpect(jsonPath("$.data[0].reviewedById").doesNotExist());
        String obaKey = jdbcTemplate.queryForObject("SELECT key FROM kazan.compliance_assets WHERE id = ?::uuid",
                String.class, oba);

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + oba + "\"],\"discoveryStatus\":\"IN_SCOPE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].key").value(obaKey));
        assertThat(count("SELECT asset_key_counter FROM kazan.compliance_settings WHERE organization_id = ?",
                tenant.organization().getId())).isEqualTo(2);
    }

    @Test
    void reviewLinked_pointsAtTheParentAndIgnoredNeedsANote() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "oba-docs", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");
        String docs = findId(tenant, "102");
        review(tenant, inScope(oba));

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + docs + "\"],\"discoveryStatus\":\"LINKED\",\"partOfAssetId\":\""
                                + oba + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].partOfAssetId").value(oba))
                .andExpect(jsonPath("$.data[0].partOfAssetKey").value("KAST-01"))
                .andExpect(jsonPath("$.data[0].key").doesNotExist());

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + docs + "\"],\"discoveryStatus\":\"IGNORED\",\"reviewNote\":\" \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_079"));
        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + docs + "\"],\"discoveryStatus\":\"IGNORED\","
                                + "\"reviewNote\":\"docs only\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reviewNote").value("docs only"))
                .andExpect(jsonPath("$.data[0].partOfAssetId").doesNotExist());
    }

    @Test
    void reviewInScope_withoutLevels_refusesTheWholeReview() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "legacy", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + oba + "\"],\"discoveryStatus\":\"IN_SCOPE\",\"ownerRole\":\"CTO\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_077"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? AND key IS NOT NULL",
                tenant.organization().getId())).isZero();
    }

    @Test
    void review_ofAnotherOrganizationsFind_isNotFound() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        stubGithub(other, List.of(repository(101, "oba", false)));
        syncNow(other);

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()), inScope(findId(other, "101"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_029"));
    }

    @Test
    void deleteAsset_discovered_isAConflictAndKeepsTheRow() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");
        review(tenant, inScope(oba));

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + oba), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_030"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", oba)).isEqualTo(1);
    }

    @Test
    void deleteAsset_withLinkedParts_setsThePartsBackToNew() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");
        MvcResult created = mockMvc.perform(in(tenant, post(ASSETS), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"Oba platform\",\"category\":\"SOFTWARE\",\"ownerRole\":\"CTO\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"HIGH\","
                                + "\"status\":\"ACTIVE\"}"))
                .andExpect(status().isCreated()).andReturn();
        String platform = read(created, "$.data.id");
        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + oba + "\"],\"discoveryStatus\":\"LINKED\",\"partOfAssetId\":\""
                                + platform + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + platform), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", platform)).isZero();
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                + "AND discovery_status = 'NEW' AND part_of_asset_id IS NULL AND reviewed_by_id IS NULL", oba))
                .isEqualTo(1);
    }

    private String linkTo(Tenant tenant, String partId, String parentId) throws Exception {
        return review(tenant, "{\"assetIds\":[\"" + partId + "\"],\"discoveryStatus\":\"LINKED\","
                + "\"partOfAssetId\":\"" + parentId + "\"}").getResponse().getContentAsString();
    }

    @Test
    void syncNow_withAClaimOlderThanFifteenMinutes_takesItOverAndRuns() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false)));
        jdbcTemplate.update("INSERT INTO kazan.compliance_discovery_sources (organization_id, source, running_since) "
                + "VALUES (?, 'GITHUB', now() - interval '16 minutes')", tenant.organization().getId());

        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].running").value(false))
                .andExpect(jsonPath("$.data[0].lastSucceededAt").exists())
                .andExpect(jsonPath("$.data[0].newCount").value(2));

        assertThat(count("SELECT count(*) FROM kazan.compliance_discovery_sources WHERE organization_id = ? "
                + "AND running_since IS NULL", tenant.organization().getId())).isEqualTo(1);
    }

    @Test
    void reviewLinked_toARetiredParent_isRefusedAndWritesNothing() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");
        String retired = createdId(postAsAdmin(tenant, ASSETS, assetBody("Old cluster", "RETIRED", "replaced")));

        MvcResult result = review(tenant, "{\"assetIds\":[\"" + oba + "\"],\"discoveryStatus\":\"LINKED\","
                + "\"partOfAssetId\":\"" + retired + "\"}");

        assertThat(result.getResponse().getStatus()).isEqualTo(422);
        assertThat(read(result, "$.error.code")).isEqualTo("KAZ_VAL_078");
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                + "AND discovery_status = 'NEW' AND part_of_asset_id IS NULL", oba)).isEqualTo(1);
    }

    @Test
    void reviewLinked_toALinkedParent_isRefused() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "oba-docs", false),
                repository(103, "oba-site", false)));
        syncNow(tenant);
        String platform = createAsset(tenant, "Oba platform");
        String docs = findId(tenant, "102");
        linkTo(tenant, docs, platform);

        MvcResult result = review(tenant, "{\"assetIds\":[\"" + findId(tenant, "103") + "\"],"
                + "\"discoveryStatus\":\"LINKED\",\"partOfAssetId\":\"" + docs + "\"}");

        assertThat(result.getResponse().getStatus()).isEqualTo(422);
        assertThat(read(result, "$.error.code")).isEqualTo("KAZ_VAL_078");
    }

    @Test
    void reviewIgnored_ofAnAssetWithRisks_isAConflictAndKeepsItInScope() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false)));
        syncNow(tenant);
        String oba = findId(tenant, "101");
        review(tenant, inScope(oba));
        createRisk(tenant, "Source code leak", oba);

        mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":[\"" + oba + "\"],\"discoveryStatus\":\"IGNORED\","
                                + "\"reviewNote\":\"dev sandbox\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_028"))
                .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(oba));

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                + "AND discovery_status = 'IN_SCOPE'", oba)).isEqualTo(1);
    }

    @Test
    void riskAndControlLinks_toAFindOutsideTheInventory_areRefused() throws Exception {
        Tenant tenant = newTenant();
        stubGithub(tenant, List.of(repository(101, "oba", false), repository(102, "oba-docs", false),
                repository(103, "sandbox", false)));
        syncNow(tenant);
        String fresh = findId(tenant, "101");
        String part = findId(tenant, "102");
        String ignored = findId(tenant, "103");
        String platform = createAsset(tenant, "Oba platform");
        linkTo(tenant, part, platform);
        review(tenant, "{\"assetIds\":[\"" + ignored + "\"],\"discoveryStatus\":\"IGNORED\","
                + "\"reviewNote\":\"dev sandbox\"}");

        for (String unkeyed : List.of(fresh, part, ignored)) {
            postAsAdmin(tenant, RISKS, riskBody("Source code leak", platform, unkeyed))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_080"))
                    .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(unkeyed));
        }
        String control = createControl(tenant, "Branch protection");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(fresh) + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_080"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                tenant.organization().getId())).isZero();
    }
}
