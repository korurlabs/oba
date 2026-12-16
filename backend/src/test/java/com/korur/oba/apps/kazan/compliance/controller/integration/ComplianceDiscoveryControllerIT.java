package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDiscoverySyncService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryMetadataPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Purpose:
 * Runs discovery against the Flyway-migrated database, with GitHub stubbed on the client spy and no Azure
 * connection: a sync writes NEW finds with their default category, a second sync refreshes the provider columns but
 * never the reviewer's and counts a repository it no longer sees as missing, a failed sync keeps the finds and stores
 * the error code, a claim older than 15 minutes is taken over, and a manual sync right after the last run is refused
 * with 429 while the scheduled sync still runs. A review hands out keys only on IN_SCOPE, keeps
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
 * @updated 2026-12-07
 */
@DisplayName("Asset discovery endpoints")
class ComplianceDiscoveryControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the manual sync.
    private static final String SYNC = "/kazan/compliance/discovery/sync";

    // Endpoint of the sync state of the sources.
    private static final String SOURCES = "/kazan/compliance/discovery/sources";

    // Endpoint of the bulk review.
    private static final String REVIEW = "/kazan/compliance/assets/review";

    // GitHub account ID of the stubbed repositories' owner.
    private static final long OWNER_ID = 9001L;

    // The GitHub client spy, stubbed per test with the repositories GitHub lists.
    @Autowired
    private GithubClient githubClient;

    // The sync the scheduler runs for each organization and source.
    @Autowired
    private ComplianceDiscoverySyncService syncService;

    /**
     * Purpose:
     * Builds a private repository of the example organization, with the topic prod.
     *
     * Bigger picture:
     * Tests vary only the id, the name and the archive state, the provider data a sync compares.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param id       the GitHub repository id
     * @param name     the repository name, without the owner
     * @param archived whether the repository is archived
     * @return the repository metadata
     */
    private static GithubRepositoryMetadataPayload aRepository(long id, String name, boolean archived) {
        return new GithubRepositoryMetadataPayload(id, "example-org/" + name, true, archived, List.of("prod"),
                OWNER_ID, "example-org", "Organization");
    }

    /**
     * Purpose:
     * Enables GitHub for the tenant and makes GitHub list the given repositories.
     *
     * Bigger picture:
     * The GitHub source is set up for the organization only while the App is enabled for it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param tenant       the organization the sync runs for
     * @param repositories what GitHub lists
     */
    private void githubListsTheRepositories(Tenant tenant, List<GithubRepositoryMetadataPayload> repositories) {
        doReturn(true).when(githubClient).isEnabledFor(tenant.organization().getId());
        doReturn(repositories).when(githubClient).listRepositoryMetadata();
    }

    /**
     * Purpose:
     * Runs a manual sync as the tenant's admin and expects it to answer 200.
     *
     * Bigger picture:
     * Most tests need stored finds before the rule they check, and a sync is how finds are stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param tenant the organization to sync
     * @throws Exception when the request cannot be performed
     */
    private void syncNow(Tenant tenant) throws Exception {
        mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null)).andExpect(status().isOk());
    }

    /**
     * Purpose:
     * Moves the last run of every source of the tenant six minutes back, past the cooldown of a manual sync.
     *
     * Bigger picture:
     * A manual sync right after the last run is refused with 429, so a test that syncs twice ends the cooldown
     * first. Only last_run_at moves, so the missing count, which reads last_succeeded_at, keeps its meaning.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param tenant the organization whose cooldown ends
     */
    private void endTheCooldown(Tenant tenant) {
        jdbcTemplate.update("UPDATE kazan.compliance_discovery_sources SET last_run_at = last_run_at - interval '6 minutes' "
                + "WHERE organization_id = ?", tenant.organization().getId());
    }

    /**
     * Purpose:
     * Reads the asset id of the tenant's find for a GitHub repository.
     *
     * Bigger picture:
     * A review names finds by asset id, which the sync assigned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param tenant     the organization of the find
     * @param externalId the GitHub repository id
     * @return the asset id
     */
    private String findOfTheRepository(Tenant tenant, String externalId) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kazan.compliance_assets WHERE organization_id = ? "
                + "AND external_id = ? AND resource_type = 'GITHUB_REPOSITORY'", String.class,
                tenant.organization().getId(), externalId);
    }

    /**
     * Purpose:
     * Reads the stored version of an asset.
     *
     * Bigger picture:
     * A sync must raise the version only when the provider data changed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param assetId the asset
     * @return its version
     */
    private long storedVersion(String assetId) {
        return count("SELECT version FROM kazan.compliance_assets WHERE id = ?::uuid", assetId);
    }

    /**
     * Purpose:
     * Reads when an asset was last seen by a sync.
     *
     * Bigger picture:
     * An unchanged find is still marked as seen, so it never counts as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param assetId the asset
     * @return its last-seen time
     */
    private Instant storedLastSeen(String assetId) {
        return jdbcTemplate.queryForObject("SELECT last_seen_at FROM kazan.compliance_assets WHERE id = ?::uuid",
                Timestamp.class, assetId).toInstant();
    }

    /**
     * Purpose:
     * Sends a review as the tenant's admin and answers the response, whatever its status.
     *
     * Bigger picture:
     * Tests that check a refusal read the status from the response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param tenant the organization of the review
     * @param body   the review body
     * @return the response
     * @throws Exception when the request cannot be performed
     */
    private MvcResult reviewAsAdmin(Tenant tenant, String body) throws Exception {
        return mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()), body)).andReturn();
    }

    /**
     * Purpose:
     * Builds the assets member of a review body: each find with the version stored for it now.
     *
     * Bigger picture:
     * A review names the version of every selected find, as a review table that is up to date sends it, so the
     * tests read it from the row instead of guessing it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param ids the IDs of the finds
     * @return the JSON member, without braces
     */
    private String findsWithTheirVersions(String... ids) {
        List<String> entries = new ArrayList<>();
        // Each find is sent with its stored version, so the review is based on the current row; an ID with no
        // row (an access check) is sent with version 0.
        for (String id : ids) {
            entries.add("{\"assetId\":\"" + id + "\",\"version\":"
                    + count("SELECT COALESCE((SELECT version FROM kazan.compliance_assets WHERE id = ?::uuid), 0)", id)
                    + "}");
        }
        return "\"assets\":[" + String.join(",", entries) + "]";
    }

    /**
     * Purpose:
     * Builds a complete IN_SCOPE review body for the finds, with owner and ratings.
     *
     * Bigger picture:
     * Taking a find into scope needs an owner and three ratings, so this is the review that hands out a key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param tenant the organization, whose OWNER member owns the finds
     * @param ids the IDs of the finds
     * @return the review body
     */
    private String anInScopeReview(Tenant tenant, String... ids) {
        return "{" + findsWithTheirVersions(ids) + ",\"discoveryStatus\":\"IN_SCOPE\","
                + "\"ownerId\":\"" + tenant.owner().getUser().getId() + "\",\"confidentiality\":\"HIGH\","
                + "\"integrity\":\"HIGH\","
                + "\"availability\":\"MEDIUM\"}";
    }

    /**
     * Purpose:
     * Reviews a find as part of a parent asset and answers the response body.
     *
     * Bigger picture:
     * Tests about linked finds need a find that is already part of another asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param tenant   the organization of the review
     * @param partId   the find that becomes a part
     * @param parentId the asset it is part of
     * @return the response body
     * @throws Exception when the request cannot be performed
     */
    private String linkTo(Tenant tenant, String partId, String parentId) throws Exception {
        return reviewAsAdmin(tenant, "{" + findsWithTheirVersions(partId) + ",\"discoveryStatus\":\"LINKED\","
                + "\"partOfAssetId\":\"" + parentId + "\"}").getResponse().getContentAsString();
    }

    @Nested
    @DisplayName("Syncing the discovery sources now")
    class SyncNow {

        @Test
        @DisplayName("A first sync stores every find as NEW without a key, with its default category and provider data, and reports the source")
        void firstSync_storesNewFindsAndReportsTheSource() throws Exception {
            // Arrange: GitHub lists a repository and an archived one.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", true)));

            // Act and Assert: the admin syncs now; the answer lists GitHub alone, idle, with three new finds and none missing.
            mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].source").value("GITHUB"))
                    .andExpect(jsonPath("$.data[0].newCount").value(3))
                    .andExpect(jsonPath("$.data[0].missingCount").value(0))
                    .andExpect(jsonPath("$.data[0].running").value(false));

            // Assert: the organization and both repositories are stored as NEW, without a key, located on GitHub.
            UUID organizationId = tenant.organization().getId();
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                    + "AND discovery_status = 'NEW' AND key IS NULL AND location = 'GitHub'", organizationId))
                    .isEqualTo(3);
            // Assert: the organization is a third-party service under its login.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                    + "AND resource_type = 'GITHUB_ORGANIZATION' AND category = 'THIRD_PARTY_SERVICE' "
                    + "AND name = 'example-org'", organizationId)).isEqualTo(1);
            // Assert: the archived repository is software with its visibility, archive state and topic.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                    + "AND external_id = '102' AND category = 'SOFTWARE' AND detail = 'private · archived' "
                    + "AND tags = '{\"prod\": \"\"}'::jsonb", organizationId)).isEqualTo(1);
        }

        @Test
        @DisplayName("A second sync refreshes the provider data but never what the reviewer wrote, and counts a repository GitHub no longer lists as missing")
        void secondSync_refreshesProviderDataKeepsTheReviewAndCountsMissing() throws Exception {
            // Arrange: a first sync stores two repositories, and the reviewer renames and relocates one.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", false)));
            syncNow(tenant);
            jdbcTemplate.update("UPDATE kazan.compliance_assets SET name = 'Oba backend', location = 'GitHub EU' "
                    + "WHERE organization_id = ? AND external_id = '101'", tenant.organization().getId());
            endTheCooldown(tenant);

            // Act and Assert: GitHub now lists only that repository, renamed and archived; the second is missing.
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba-renamed", true)));
            mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].newCount").value(3))
                    .andExpect(jsonPath("$.data[0].missingCount").value(1));

            // Assert: the reviewer's name and location stay, the provider name and detail change, and no row is lost.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                    + "AND external_id = '101' AND name = 'Oba backend' AND location = 'GitHub EU' "
                    + "AND resource_name = 'example-org/oba-renamed' AND detail = 'private · archived'",
                    tenant.organization().getId())).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ?",
                    tenant.organization().getId())).isEqualTo(3);
        }

        @Test
        @DisplayName("A sync keeps the version of every find whose provider data is unchanged and raises it only on a change")
        void repeatedSync_unchangedFindsKeepTheirVersionAndAChangedFindGetsANewOne() throws Exception {
            // Arrange: a first sync stores two repositories, and their versions and last-seen time are noted.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            String legacy = findOfTheRepository(tenant, "102");
            long obaVersion = storedVersion(oba);
            long legacyVersion = storedVersion(legacy);
            Instant firstSeen = storedLastSeen(oba);

            // Act: a second sync finds both repositories unchanged.
            endTheCooldown(tenant);
            syncNow(tenant);

            // Assert: both keep their version, and the sync still marks them as seen.
            assertThat(storedVersion(oba)).isEqualTo(obaVersion);
            assertThat(storedVersion(legacy)).isEqualTo(legacyVersion);
            assertThat(storedLastSeen(oba)).isAfter(firstSeen);

            // Act: a third sync finds one repository archived.
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", true)));
            endTheCooldown(tenant);
            syncNow(tenant);

            // Assert: only the archived repository gets a new version.
            assertThat(storedVersion(oba)).isEqualTo(obaVersion);
            assertThat(storedVersion(legacy)).isGreaterThan(legacyVersion);
        }

        @Test
        @DisplayName("A failed sync keeps the stored finds, stores the error code and counts nothing as missing")
        void providerFails_keepsTheFindsAndStoresTheErrorCode() throws Exception {
            // Arrange: a first sync stores a repository, then GitHub cuts its list short.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_REPOSITORY_LIST_TRUNCATED))
                    .when(githubClient).listRepositoryMetadata();
            endTheCooldown(tenant);

            // Act and Assert: the sync answers with the GitHub error, no missing find and the two stored finds still new.
            mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].lastError").value("GHB_UPS_004"))
                    .andExpect(jsonPath("$.data[0].missingCount").value(0))
                    .andExpect(jsonPath("$.data[0].newCount").value(2));
        }

        @Test
        @DisplayName("A sync while the only source is already running is refused with 409 KAZ_STA_029")
        void onlySourceAlreadyRunning_isAConflict() throws Exception {
            // Arrange: GitHub is set up and another sync claimed it just now.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of());
            jdbcTemplate.update("INSERT INTO kazan.compliance_discovery_sources (organization_id, source, running_since) "
                    + "VALUES (?, 'GITHUB', now())", tenant.organization().getId());

            // Act and Assert: the admin's sync is refused as a conflict.
            mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_029"));
        }

        @Test
        @DisplayName("A manual sync right after the last run is refused with 429 and Retry-After, while the scheduled sync still runs")
        void secondSyncRightAfterTheFirst_isRefusedButTheScheduledSyncRuns() throws Exception {
            // Arrange: a first sync stores a repository, then GitHub lists a second one.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", false)));

            // Act and Assert: the admin's second sync is refused. The wait, at most the five-minute cooldown, is only
            // in the Retry-After header, and the body carries no error values.
            MvcResult refused = mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_004"))
                    .andExpect(jsonPath("$.error.errorValues").doesNotExist())
                    .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                    .andReturn();
            long retryAfter = Long.parseLong(refused.getResponse().getHeader(HttpHeaders.RETRY_AFTER));
            assertThat(retryAfter).isBetween(1L, 300L);

            // Assert: the refused sync read nothing, so the second repository is not stored.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                    + "AND external_id = '102'", tenant.organization().getId())).isZero();

            // Act: the scheduler syncs GitHub for the organization at the same moment.
            boolean ran = syncService.sync(tenant.organization().getId(), ComplianceAssetSource.GITHUB);

            // Assert: the scheduled sync ran and stored the second repository.
            assertThat(ran).isTrue();
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? "
                    + "AND external_id = '102'", tenant.organization().getId())).isEqualTo(1);
        }

        @Test
        @DisplayName("A claim older than 15 minutes is taken over, so a dead sync never blocks the next one")
        void claimOlderThanFifteenMinutes_isTakenOverAndRuns() throws Exception {
            // Arrange: GitHub lists a repository and a sync claimed the source 16 minutes ago.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            jdbcTemplate.update("INSERT INTO kazan.compliance_discovery_sources (organization_id, source, running_since) "
                    + "VALUES (?, 'GITHUB', now() - interval '16 minutes')", tenant.organization().getId());

            // Act and Assert: the admin's sync runs and succeeds, storing the organization and the repository.
            mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].running").value(false))
                    .andExpect(jsonPath("$.data[0].lastSucceededAt").exists())
                    .andExpect(jsonPath("$.data[0].newCount").value(2));

            // Assert: the claim is released.
            assertThat(count("SELECT count(*) FROM kazan.compliance_discovery_sources WHERE organization_id = ? "
                    + "AND running_since IS NULL", tenant.organization().getId())).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Listing the discovery sources")
    class ListSources {

        @Test
        @DisplayName("A member sees the source list but may neither sync nor review, because only admins change the inventory")
        void member_seesTheSourcesButMayNotSyncOrReview() throws Exception {
            // Arrange: GitHub is set up for the organization and never synced.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of());

            // Act and Assert: the member sees GitHub without a last run.
            mockMvc.perform(in(tenant, get(SOURCES), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].source").value("GITHUB"))
                    .andExpect(jsonPath("$.data[0].lastRunAt").doesNotExist());
            // Act and Assert: the member's sync and review are forbidden.
            mockMvc.perform(in(tenant, post(SYNC), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isForbidden());
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.member().getUser()),
                            anInScopeReview(tenant, UUID.randomUUID().toString())))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Reviewing discovered finds")
    class ReviewAssets {

        @Test
        @DisplayName("IN_SCOPE hands out a key once; a find sent back to NEW keeps its key, and taking it into scope again takes no new number")
        void inScope_handsOutKeysOnceAndKeepsThemThroughNew() throws Exception {
            // Arrange: a sync stores two repositories.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            String legacy = findOfTheRepository(tenant, "102");

            // Act: the admin takes both into scope.
            MvcResult first = reviewAsAdmin(tenant, anInScopeReview(tenant, oba, legacy));
            // Assert: both get the first two keys, HIGH criticality and the admin as reviewer.
            assertThat(first.getResponse().getStatus()).isEqualTo(200);
            List<String> keys = JsonPath.read(first.getResponse().getContentAsString(),
                    "$.data[*].key");
            assertThat(keys).containsExactlyInAnyOrder("KAST-01", "KAST-02");
            assertThat(read(first, "$.data[0].criticality")).isEqualTo("HIGH");
            assertThat(read(first, "$.data[0].reviewedById")).isEqualTo(tenant.admin().getUser().getId().toString());

            // Act and Assert: the admin sends one back to NEW, which clears the reviewer.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(oba) + ",\"discoveryStatus\":\"NEW\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].discoveryStatus").value("NEW"))
                    .andExpect(jsonPath("$.data[0].reviewedById").doesNotExist());
            // Arrange: the key the find kept.
            String obaKey = jdbcTemplate.queryForObject("SELECT key FROM kazan.compliance_assets WHERE id = ?::uuid",
                    String.class, oba);

            // Act and Assert: taking it into scope again keeps that key, and the counter stays at two.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(oba) + ",\"discoveryStatus\":\"IN_SCOPE\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].key").value(obaKey));
            assertThat(count("SELECT counter FROM shrine.key_sequences WHERE organization_id = ? AND kind = 'ASSET'",
                    tenant.organization().getId())).isEqualTo(2);
        }

        @Test
        @DisplayName("A linked find points at its parent and gets no key; ignoring it needs a note, and drops the parent")
        void linkedAndIgnored_pointAtTheParentAndNeedANote() throws Exception {
            // Arrange: a sync stores two repositories and the first is taken into scope.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "oba-docs", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            String docs = findOfTheRepository(tenant, "102");
            reviewAsAdmin(tenant, anInScopeReview(tenant, oba));

            // Act and Assert: the docs repository is linked to it and shows the parent's key, with no key of its own.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(docs) + ",\"discoveryStatus\":\"LINKED\",\"partOfAssetId\":\""
                                    + oba + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].partOf.id").value(oba))
                    .andExpect(jsonPath("$.data[0].partOf.key").value("KAST-01"))
                    .andExpect(jsonPath("$.data[0].key").doesNotExist());

            // Act and Assert: ignoring it with a blank note is refused with 422 KAZ_VAL_079.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(docs) + ",\"discoveryStatus\":\"IGNORED\",\"reviewNote\":\" \"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_079"));
            // Act and Assert: ignoring it with a note stores the note and drops the parent.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(docs) + ",\"discoveryStatus\":\"IGNORED\","
                                    + "\"reviewNote\":\"docs only\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].reviewNote").value("docs only"))
                    .andExpect(jsonPath("$.data[0].partOfAssetId").doesNotExist());
        }

        @Test
        @DisplayName("An IN_SCOPE review without the three ratings is refused with 422 KAZ_VAL_077, and no find gets a key")
        void inScopeWithoutRatings_refusesTheWholeReview() throws Exception {
            // Arrange: a sync stores two repositories.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "legacy", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");

            // Act and Assert: the admin takes one into scope with an owner but no ratings, which is refused.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(oba) + ",\"discoveryStatus\":\"IN_SCOPE\",\"ownerId\":\""
                                    + tenant.owner().getUser().getId() + "\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_077"));

            // Assert: no asset of the organization has a key.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE organization_id = ? AND key IS NOT NULL",
                    tenant.organization().getId())).isZero();
        }

        @Test
        @DisplayName("A find of another organization reads as missing, with 404 KAZ_NOT_029")
        void findOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange: another organization has a stored find.
            Tenant tenant = newTenant();
            Tenant other = newTenant();
            githubListsTheRepositories(other, List.of(aRepository(101, "oba", false)));
            syncNow(other);

            // Act and Assert: the admin's review of that find is answered as not found.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()), anInScopeReview(tenant, findOfTheRepository(other, "101"))))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_029"));
        }

        @Test
        @DisplayName("A find cannot be part of a retired asset: 422 KAZ_VAL_078, and the find stays NEW")
        void linkedToARetiredParent_isRefusedAndWritesNothing() throws Exception {
            // Arrange: a stored find and a retired manual asset.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            String retired = createdId(postAsAdmin(tenant, ASSETS, assetBody(tenant, "Old cluster", "RETIRED", "replaced")));

            // Act: the admin links the find to the retired asset.
            MvcResult linkReview = reviewAsAdmin(tenant, "{" + findsWithTheirVersions(oba) + ",\"discoveryStatus\":\"LINKED\","
                    + "\"partOfAssetId\":\"" + retired + "\"}");

            // Assert: the review is refused and the find is still NEW without a parent.
            assertThat(linkReview.getResponse().getStatus()).isEqualTo(422);
            assertThat(read(linkReview, "$.error.code")).isEqualTo("KAZ_VAL_078");
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                    + "AND discovery_status = 'NEW' AND part_of_asset_id IS NULL", oba)).isEqualTo(1);
        }

        @Test
        @DisplayName("A find cannot be part of a find that is itself a part: 422 KAZ_VAL_078")
        void linkedToALinkedParent_isRefused() throws Exception {
            // Arrange: three stored repositories, the docs repository linked to a manual platform asset.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "oba-docs", false),
                    aRepository(103, "oba-site", false)));
            syncNow(tenant);
            String platform = createAsset(tenant, "Oba platform");
            String docs = findOfTheRepository(tenant, "102");
            linkTo(tenant, docs, platform);

            // Act: the admin links the site repository to the docs repository.
            MvcResult linkReview = reviewAsAdmin(tenant, "{" + findsWithTheirVersions(findOfTheRepository(tenant, "103")) + ","
                    + "\"discoveryStatus\":\"LINKED\",\"partOfAssetId\":\"" + docs + "\"}");

            // Assert: the review is refused.
            assertThat(linkReview.getResponse().getStatus()).isEqualTo(422);
            assertThat(read(linkReview, "$.error.code")).isEqualTo("KAZ_VAL_078");
        }

        @Test
        @DisplayName("An asset that risks name cannot be ignored: 409 KAZ_STA_028 names it, and it stays in scope")
        void ignoringAnAssetWithRisks_isAConflictAndKeepsItInScope() throws Exception {
            // Arrange: a stored find taken into scope, and a risk on it.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            reviewAsAdmin(tenant, anInScopeReview(tenant, oba));
            createRisk(tenant, "Source code leak", oba);

            // Act and Assert: the admin's ignore is refused with the asset named.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(oba) + ",\"discoveryStatus\":\"IGNORED\","
                                    + "\"reviewNote\":\"dev sandbox\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_028"))
                    .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(oba));

            // Assert: the asset is still in scope.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                    + "AND discovery_status = 'IN_SCOPE'", oba)).isEqualTo(1);
        }

        @Test
        @DisplayName("A review naming an older version is refused with 409 KAZ_STA_032, the find and its stored version, and writes nothing")
        void olderVersion_isAConflictAndWritesNothing() throws Exception {
            // Arrange: a stored find, a review body with its version now, and that review sent once.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            String staleBody = anInScopeReview(tenant, oba);
            MvcResult first = reviewAsAdmin(tenant, staleBody);
            // Arrange: the first review succeeded and answered the new stored version.
            assertThat(first.getResponse().getStatus()).isEqualTo(200);
            long stored = count("SELECT version FROM kazan.compliance_assets WHERE id = ?::uuid", oba);
            assertThat(((Number) JsonPath.read(first.getResponse().getContentAsString(),
                    "$.data[0].version")).longValue()).isEqualTo(stored);

            // Act and Assert: the same body, now stale, asks for NEW and is refused with the stored version.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            staleBody.replace("IN_SCOPE", "NEW")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_032"))
                    .andExpect(jsonPath("$.error.errorValues.assetId").value(oba))
                    .andExpect(jsonPath("$.error.errorValues.version").value(stored));

            // Assert: the find is still in scope.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                    + "AND discovery_status = 'IN_SCOPE'", oba)).isEqualTo(1);
        }

        @Test
        @DisplayName("A review whose find carries no version is refused with 422 GEN_VAL_001 and writes nothing")
        void withoutAVersion_isRefused() throws Exception {
            // Arrange: a stored find.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");

            // Act and Assert: the admin's review without a version is refused.
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{\"assets\":[{\"assetId\":\"" + oba + "\"}],\"discoveryStatus\":\"IGNORED\","
                                    + "\"reviewNote\":\"dev sandbox\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

            // Assert: the find is still NEW.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                    + "AND discovery_status = 'NEW'", oba)).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Deleting an asset that discovery knows")
    class DeleteAsset {

        @Test
        @DisplayName("A discovered asset cannot be deleted: 409 KAZ_STA_030, and the row stays")
        void discoveredAsset_isAConflictAndKeepsTheRow() throws Exception {
            // Arrange: a stored find taken into scope.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            reviewAsAdmin(tenant, anInScopeReview(tenant, oba));

            // Act and Assert: the admin's delete is refused.
            mockMvc.perform(in(tenant, delete(ASSETS + "/" + oba), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_030"));

            // Assert: the asset is still stored.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", oba)).isEqualTo(1);
        }

        @Test
        @DisplayName("Deleting an asset sets its linked parts back to NEW, without parent or reviewer")
        void assetWithLinkedParts_setsThePartsBackToNew() throws Exception {
            // Arrange: a stored find linked as part of a manual platform asset.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false)));
            syncNow(tenant);
            String oba = findOfTheRepository(tenant, "101");
            MvcResult created = mockMvc.perform(in(tenant, post(ASSETS), jwtOf(tenant.admin().getUser()),
                            "{\"name\":\"Oba platform\",\"category\":\"SOFTWARE\",\"ownerId\":\""
                                    + tenant.owner().getUser().getId() + "\","
                                    + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"HIGH\","
                                    + "\"status\":\"ACTIVE\"}"))
                    .andExpect(status().isCreated()).andReturn();
            String platform = read(created, "$.data.id");
            mockMvc.perform(in(tenant, put(REVIEW), jwtOf(tenant.admin().getUser()),
                            "{" + findsWithTheirVersions(oba) + ",\"discoveryStatus\":\"LINKED\",\"partOfAssetId\":\""
                                    + platform + "\"}"))
                    .andExpect(status().isOk());

            // Act: the admin deletes the platform asset.
            mockMvc.perform(in(tenant, delete(ASSETS + "/" + platform), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());

            // Assert: the platform is gone and its part is NEW again, without parent or reviewer.
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", platform)).isZero();
            assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid "
                    + "AND discovery_status = 'NEW' AND part_of_asset_id IS NULL AND reviewed_by_id IS NULL", oba))
                    .isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Linking risks and controls to discovered finds")
    class RiskAndControlLinks {

        @Test
        @DisplayName("A NEW, LINKED or IGNORED find is refused as the asset of a risk or a control with 422 KAZ_VAL_080")
        void findsOutsideTheInventory_areRefusedAsRiskAndControlLinks() throws Exception {
            // Arrange: a NEW find, a find linked to a manual platform and an ignored find.
            Tenant tenant = newTenant();
            githubListsTheRepositories(tenant, List.of(aRepository(101, "oba", false), aRepository(102, "oba-docs", false),
                    aRepository(103, "sandbox", false)));
            syncNow(tenant);
            String fresh = findOfTheRepository(tenant, "101");
            String part = findOfTheRepository(tenant, "102");
            String ignored = findOfTheRepository(tenant, "103");
            String platform = createAsset(tenant, "Oba platform");
            linkTo(tenant, part, platform);
            reviewAsAdmin(tenant, "{" + findsWithTheirVersions(ignored) + ",\"discoveryStatus\":\"IGNORED\","
                    + "\"reviewNote\":\"dev sandbox\"}");

            // Act and Assert: a risk on the platform and each find outside the inventory is refused, naming the find.
            for (String unkeyed : List.of(fresh, part, ignored)) {
                postAsAdmin(tenant, RISKS, riskBody(tenant, "Source code leak", platform, unkeyed))
                        .andExpect(status().isUnprocessableEntity())
                        .andExpect(jsonPath("$.error.code").value("KAZ_VAL_080"))
                        .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(unkeyed));
            }
            // Act and Assert: a control protecting the NEW find is refused too.
            String control = createControl(tenant, "Branch protection");
            putAsAdmin(tenant, CONTROLS + "/" + control, controlUpdateBody("Branch protection", idArray(fresh),
                    controlVersion(control)))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_080"));

            // Assert: no risk was stored.
            assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }
    }
}
