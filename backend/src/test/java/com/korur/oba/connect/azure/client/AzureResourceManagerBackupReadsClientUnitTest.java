package com.korur.oba.connect.azure.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.mapper.AzureResourceManagerPayloadMapperImpl;
import com.korur.oba.connect.azure.mock_data.AzureConnectionMocks;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The Azure Backup and storage account reads of the Resource Manager client, against recorded
 * answer shapes.
 */
class AzureResourceManagerBackupReadsClientUnitTest {

    private static final UUID SUBSCRIPTION_ID = AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID;
    private static final String VAULT_URL = "https://management.azure.com/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/vault-1";
    private static final String DP_VERSION = "?api-version=2026-07-01";
    private static final String BLOB_SERVICE_URL = "https://management.azure.com/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/rg-data/providers/Microsoft.Storage/storageAccounts/stdata/blobServices/default";
    private static final String STORAGE_VERSION = "?api-version=2026-09-01";
    private static final String INSTANCE_ID = "/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/vault-1/backupInstances/inst-1";

    private final AzureConnectionTokenProvider tokenProvider = mock(AzureConnectionTokenProvider.class);
    private MockRestServiceServer server;
    private AzureResourceManagerClient client;
    private AzureConnection connection;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = AzureConnectionMocks.restClientBuilder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AzureResourceManagerClient(builder.build(), tokenProvider,
                new AzureResourceManagerPayloadMapperImpl(), mock(LoggingService.class));
        connection = AzureConnectionMocks.connection();
        when(tokenProvider.getAccessToken(any())).thenReturn(AzureConnectionMocks.TOKEN);
    }

    private void expectPage(String url, String body) {
        server.expect(requestTo(url))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + AzureConnectionMocks.TOKEN))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private void expectStatus(String url, HttpStatus status) {
        server.expect(requestTo(url)).andRespond(withStatus(status));
    }

    private static AzureResourceId vault() {
        return new AzureResourceId(SUBSCRIPTION_ID, "rg-backup", "Microsoft.DataProtection", "backupVaults",
                "vault-1", null);
    }

    private static AzureResourceId instance() {
        return new AzureResourceId(SUBSCRIPTION_ID, "rg-backup", "Microsoft.DataProtection", "backupInstances",
                "inst-1", "vault-1");
    }

    private static AzureResourceId storageAccount() {
        return new AzureResourceId(SUBSCRIPTION_ID, "rg-data", "Microsoft.Storage", "storageAccounts", "stdata",
                null);
    }

    private static String instanceBody(String id, String name, String datasourceType, String resourceId,
                                       String resourceName, String policyInfo, String protectionStatus) {
        return "{\"id\":" + quote(id) + ",\"name\":" + quote(name) + ",\"properties\":{\"dataSourceInfo\":{"
                + "\"datasourceType\":" + quote(datasourceType) + ",\"resourceID\":" + quote(resourceId)
                + ",\"resourceName\":" + quote(resourceName) + "}"
                + (policyInfo == null ? "" : ",\"policyInfo\":" + policyInfo)
                + (protectionStatus == null ? "" : ",\"protectionStatus\":{\"status\":\"" + protectionStatus + "\"}")
                + "}}";
    }

    private static String quote(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value + "\"";
    }

    private static String blobPolicyInfo(String containers, boolean autoProtection, String rules) {
        return "{\"policyId\":\"/subscriptions/x/backupPolicies/blob-policy\",\"policyParameters\":{"
                + "\"backupDatasourceParametersList\":[{\"objectType\":\"BlobBackupDatasourceParameters\","
                + "\"containersList\":" + containers + ",\"autoProtectionSettings\":{\"enabled\":" + autoProtection
                + ",\"rules\":" + rules + "}}]}}";
    }

    private static String job(String name, String category, String instanceId, String start, String end,
                              String duration, String status, boolean userTriggered, String errorCode) {
        String errors = "";
        if (errorCode != null) {
            errors = ",\"errorDetails\":[{\"code\":\"" + errorCode + "\"}]";
        }
        return "{\"name\":\"" + name + "\",\"properties\":{\"operationCategory\":\"" + category
                + "\",\"backupInstanceId\":\"" + instanceId + "\",\"startTime\":" + quote(start)
                + ",\"endTime\":" + quote(end) + ",\"duration\":" + quote(duration) + ",\"status\":\"" + status
                + "\",\"isUserTriggered\":" + userTriggered + errors + "}}";
    }

    private static String page(String nextLink, String... items) {
        String next = "";
        if (nextLink != null) {
            next = ",\"nextLink\":\"" + nextLink + "\"";
        }
        return "{\"value\":[" + String.join(",", items) + "]" + next + "}";
    }

    private static void assertUnexpectedResponse(ApplicationException exception) {
        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
    }

    @Nested
    @DisplayName("getBackupVaultName")
    class GetBackupVaultName {

        @Test
        @DisplayName("The vault is read in Data Protection and its name is returned as Azure spells it")
        void vaultExists_returnsAzuresSpelling() {
            // Arrange: Azure knows the vault under a different capitalisation.
            expectPage(VAULT_URL + DP_VERSION, "{\"name\":\"Vault-1\",\"type\":\"Microsoft.DataProtection/backupVaults\"}");

            // Act: read the vault.
            Optional<String> result = client.getBackupVaultName(connection, vault());

            // Assert: Azure's spelling is returned.
            assertThat(result).contains("Vault-1");
            server.verify();
        }

        @Test
        @DisplayName("A vault answer without a name falls back to the name asked for")
        void answerWithoutName_returnsAskedName() {
            // Arrange: Azure answers without a name.
            expectPage(VAULT_URL + DP_VERSION, "{\"type\":\"Microsoft.DataProtection/backupVaults\"}");

            // Act: read the vault.
            Optional<String> result = client.getBackupVaultName(connection, vault());

            // Assert: the asked name stands in.
            assertThat(result).contains("vault-1");
        }

        @Test
        @DisplayName("A vault Azure does not have reads as empty")
        void notFound_isEmpty() {
            // Arrange: Azure answers 404.
            expectStatus(VAULT_URL + DP_VERSION, HttpStatus.NOT_FOUND);

            // Act: read the vault.
            Optional<String> result = client.getBackupVaultName(connection, vault());

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("A refused identity is reported as refused credentials")
        void forbidden_isCredentialsRefused() {
            // Arrange: Azure answers 403.
            expectStatus(VAULT_URL + DP_VERSION, HttpStatus.FORBIDDEN);

            // Act: read the vault.
            ApplicationException exception =
                    assertThrows(ApplicationException.class, () -> client.getBackupVaultName(connection, vault()));

            // Assert: the credentials error code.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
        }
    }

    @Nested
    @DisplayName("listBackupInstances")
    class ListBackupInstances {

        @Test
        @DisplayName("A blob instance keeps its containers, auto-protection, excluded prefixes and protection state")
        void blobInstance_isReadInFull() {
            // Arrange: one page with a blob instance that copies two containers.
            String rules = "[{\"type\":\"Exclude\",\"pattern\":\"tmp-\"},{\"type\":\"Include\",\"pattern\":\"keep-\"}]";
            expectPage(VAULT_URL + "/backupInstances" + DP_VERSION, page(null,
                    instanceBody(INSTANCE_ID, "inst-1", "Microsoft.Storage/storageAccounts/blobServices",
                            "/subscriptions/x/storageAccounts/stdata", "stdata",
                            blobPolicyInfo("[\"docs\",\"docs\",\" \",\"media\"]", true, rules),
                            "ProtectionConfigured")));

            // Act: list the instances.
            Optional<List<AzureBackupInstancePayload>> result = client.listBackupInstances(connection, vault());

            // Assert: the instance is complete, duplicates and blank names are dropped, only Exclude rules count.
            assertThat(result).isPresent();
            assertThat(result.get()).containsExactly(new AzureBackupInstancePayload(INSTANCE_ID, "inst-1",
                    "Microsoft.Storage/storageAccounts/blobServices", "/subscriptions/x/storageAccounts/stdata",
                    "stdata", "/subscriptions/x/backupPolicies/blob-policy", true, List.of("docs", "media"), true,
                    List.of("tmp-")));
        }

        @Test
        @DisplayName("An instance without policy information or a configured protection reads as not protected")
        void instanceWithoutPolicy_isNotProtected() {
            // Arrange: a PostgreSQL instance with no policy info and a stopped protection.
            expectPage(VAULT_URL + "/backupInstances" + DP_VERSION, page(null,
                    instanceBody(INSTANCE_ID, "inst-1", "Microsoft.DBforPostgreSQL/flexibleServers",
                            "/subscriptions/x/flexibleServers/pg", "pg", null, "ProtectionStopped")));

            // Act: list the instances.
            Optional<List<AzureBackupInstancePayload>> result = client.listBackupInstances(connection, vault());

            // Assert: no policy, not configured, no containers.
            assertThat(result).isPresent();
            AzureBackupInstancePayload payload = result.get().get(0);
            assertThat(payload.policyId()).isNull();
            assertThat(payload.protectionConfigured()).isFalse();
            assertThat(payload.protectedContainers()).isEmpty();
            assertThat(payload.autoProtectContainers()).isFalse();
            assertThat(payload.excludedContainerPrefixes()).isEmpty();
        }

        @Test
        @DisplayName("Two pages are followed and an instance without its protected resource is left out")
        void twoPages_areFollowedAndIncompleteItemsLeftOut() {
            // Arrange: a first page with a good and an incomplete instance and a next page with one.
            String nextUrl = VAULT_URL + "/backupInstances" + DP_VERSION + "&%24skiptoken=p2";
            expectPage(VAULT_URL + "/backupInstances" + DP_VERSION, page(nextUrl,
                    instanceBody(INSTANCE_ID, "inst-1", "T", "/r/1", "one", null, "ProtectionConfigured"),
                    "{\"id\":\"/x\",\"name\":\"broken\",\"properties\":{}}"));
            expectPage(nextUrl, page(null,
                    instanceBody("/i/2", "inst-2", "T", "/r/2", "two", null, "ProtectionConfigured")));

            // Act: list the instances.
            Optional<List<AzureBackupInstancePayload>> result = client.listBackupInstances(connection, vault());

            // Assert: both complete instances in Azure's order.
            assertThat(result).isPresent();
            assertThat(result.get()).extracting(AzureBackupInstancePayload::name).containsExactly("inst-1", "inst-2");
            server.verify();
        }

        @Test
        @DisplayName("A vault Azure does not have reads as empty")
        void vaultNotFound_isEmpty() {
            // Arrange: Azure answers 404 on the first page.
            expectStatus(VAULT_URL + "/backupInstances" + DP_VERSION, HttpStatus.NOT_FOUND);

            // Act: list the instances.
            Optional<List<AzureBackupInstancePayload>> result = client.listBackupInstances(connection, vault());

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("A 404 on a later page is refused as an unexpected response")
        void notFoundOnLaterPage_isRefused() {
            // Arrange: a first page that links on and a second page that is gone.
            String nextUrl = VAULT_URL + "/backupInstances" + DP_VERSION + "&%24skiptoken=p2";
            expectPage(VAULT_URL + "/backupInstances" + DP_VERSION, page(nextUrl));
            expectStatus(nextUrl, HttpStatus.NOT_FOUND);

            // Act: list the instances.
            ApplicationException exception =
                    assertThrows(ApplicationException.class, () -> client.listBackupInstances(connection, vault()));

            // Assert: the answer is refused.
            assertUnexpectedResponse(exception);
        }

        @Test
        @DisplayName("A next link to another host is refused before the token is sent there")
        void nextLinkToAnotherHost_isRefused() {
            // Arrange: a first page whose next link leaves Resource Manager.
            expectPage(VAULT_URL + "/backupInstances" + DP_VERSION, page("https://evil.example/next"));

            // Act: list the instances.
            ApplicationException exception =
                    assertThrows(ApplicationException.class, () -> client.listBackupInstances(connection, vault()));

            // Assert: the link is refused and no second request was made.
            assertUnexpectedResponse(exception);
            server.verify();
        }

        @Test
        @DisplayName("A next link that never ends stops at the page limit")
        void endlessNextLinks_stopAtThePageLimit() {
            // Arrange: every page links to the same next page.
            String nextUrl = VAULT_URL + "/backupInstances" + DP_VERSION + "&%24skiptoken=again";
            expectPage(VAULT_URL + "/backupInstances" + DP_VERSION, page(nextUrl));
            for (int index = 1; index < 50; index++) {
                expectPage(nextUrl, page(nextUrl));
            }

            // Act: list the instances.
            ApplicationException exception =
                    assertThrows(ApplicationException.class, () -> client.listBackupInstances(connection, vault()));

            // Assert: the run is refused after 50 pages.
            assertUnexpectedResponse(exception);
            server.verify();
        }
    }

    @Nested
    @DisplayName("getBackupInstance")
    class GetBackupInstance {

        @Test
        @DisplayName("One instance is read by its name inside its vault")
        void instanceExists_isReturned() {
            // Arrange: Azure answers the instance.
            expectPage(VAULT_URL + "/backupInstances/inst-1" + DP_VERSION,
                    instanceBody(INSTANCE_ID, "inst-1", "T", "/r/1", "one", null, "ProtectionConfigured"));

            // Act: read the instance.
            Optional<AzureBackupInstancePayload> result = client.getBackupInstance(connection, instance());

            // Assert: the instance is returned.
            assertThat(result).isPresent();
            assertThat(result.get().resourceName()).isEqualTo("one");
            assertThat(result.get().protectionConfigured()).isTrue();
        }

        @Test
        @DisplayName("An instance Azure no longer has reads as empty")
        void notFound_isEmpty() {
            // Arrange: Azure answers 404.
            expectStatus(VAULT_URL + "/backupInstances/inst-1" + DP_VERSION, HttpStatus.NOT_FOUND);

            // Act: read the instance.
            Optional<AzureBackupInstancePayload> result = client.getBackupInstance(connection, instance());

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("An answer that names no protected resource is refused")
        void incompleteAnswer_isRefused() {
            // Arrange: Azure answers an instance without properties.
            expectPage(VAULT_URL + "/backupInstances/inst-1" + DP_VERSION, "{\"id\":\"/x\",\"name\":\"inst-1\"}");

            // Act: read the instance.
            ApplicationException exception =
                    assertThrows(ApplicationException.class, () -> client.getBackupInstance(connection, instance()));

            // Assert: the answer is refused.
            assertUnexpectedResponse(exception);
        }
    }

    @Nested
    @DisplayName("getBackupPolicy")
    class GetBackupPolicy {

        private static final String POLICY_URL = VAULT_URL + "/backupPolicies/blob-policy" + DP_VERSION;

        private String policyBody(String interval, String retention) {
            return "{\"name\":\"blob-policy\",\"properties\":{\"policyRules\":["
                    + "{\"objectType\":\"AzureBackupRule\",\"dataStore\":{\"dataStoreType\":\"VaultStore\"},"
                    + "\"trigger\":{\"schedule\":{\"repeatingTimeIntervals\":[" + interval + "]}}},"
                    + "{\"objectType\":\"AzureRetentionRule\",\"isDefault\":false,\"lifecycles\":["
                    + "{\"sourceDataStore\":{\"dataStoreType\":\"VaultStore\"},\"deleteAfter\":{\"duration\":\"P7D\"}}]},"
                    + "{\"objectType\":\"AzureRetentionRule\",\"isDefault\":true,\"lifecycles\":["
                    + "{\"sourceDataStore\":{\"dataStoreType\":\"OperationalStore\"},\"deleteAfter\":{\"duration\":\"P1D\"}},"
                    + "{\"sourceDataStore\":{\"dataStoreType\":\"VaultStore\"},\"deleteAfter\":{\"duration\":"
                    + retention + "}}]}]}}";
        }

        @Test
        @DisplayName("The vault schedule and the default vault retention are read")
        void policy_givesScheduleAndRetention() {
            // Arrange: a daily policy at 04:00 UTC keeping copies for 90 days.
            expectPage(POLICY_URL, policyBody("\"R/2025-10-07T04:00:00+00:00/P1D\"", "\"P90D\""));
            AzureResourceId policyVault = vault();

            // Act: read the policy.
            Optional<AzureBackupPolicyPayload> result = client.getBackupPolicy(connection, policyVault, "blob-policy");

            // Assert: time, period and days; the non-default and operational rules are ignored.
            assertThat(result).contains(new AzureBackupPolicyPayload("blob-policy", LocalTime.of(4, 0), "P1D", 90));
        }

        @Test
        @DisplayName("A schedule or retention Azure writes unreadably is left empty")
        void unreadableValues_areLeftEmpty() {
            // Arrange: a schedule and a retention in no documented form.
            expectPage(POLICY_URL, policyBody("\"every day\"", "\"forever\""));

            // Act: read the policy.
            Optional<AzureBackupPolicyPayload> result = client.getBackupPolicy(connection, vault(), "blob-policy");

            // Assert: the policy is returned with the values empty.
            assertThat(result).contains(new AzureBackupPolicyPayload("blob-policy", null, null, null));
        }

        @Test
        @DisplayName("A policy without rules has neither schedule nor retention")
        void policyWithoutRules_hasNoValues() {
            // Arrange: a policy with no properties.
            expectPage(POLICY_URL, "{\"name\":\"blob-policy\"}");

            // Act: read the policy.
            Optional<AzureBackupPolicyPayload> result = client.getBackupPolicy(connection, vault(), "blob-policy");

            // Assert: all values are empty.
            assertThat(result).contains(new AzureBackupPolicyPayload("blob-policy", null, null, null));
        }

        @Test
        @DisplayName("A policy Azure does not have reads as empty")
        void notFound_isEmpty() {
            // Arrange: Azure answers 404.
            expectStatus(POLICY_URL, HttpStatus.NOT_FOUND);

            // Act: read the policy.
            Optional<AzureBackupPolicyPayload> result = client.getBackupPolicy(connection, vault(), "blob-policy");

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("listBackupJobs")
    class ListBackupJobs {

        private static final String JOBS_URL = VAULT_URL + "/backupJobs" + DP_VERSION;

        @Test
        @DisplayName("Only the Backup jobs of the instance are kept, its id compared ignoring case")
        void jobs_areFilteredToTheInstance() {
            // Arrange: a backup of the instance, a restore of it, and a backup of another instance.
            expectPage(JOBS_URL, page(null,
                    job("job-1", "Backup", INSTANCE_ID.toUpperCase(), "2026-12-08T04:00:00Z",
                            "2026-12-08T04:16:57Z", "00:16:57.4551819", "Completed", false, null),
                    job("job-2", "Restore", INSTANCE_ID, "2026-12-08T05:00:00Z", null, null, "Completed", false,
                            null),
                    job("job-3", "Backup", "/other/instance", "2026-12-08T06:00:00Z", null, null, "Completed",
                            false, null)));

            // Act: list the jobs of the instance.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: only the backup of the instance, with its times and duration.
            assertThat(result).isPresent();
            assertThat(result.get()).containsExactly(new AzureBackupJobPayload("job-1",
                    Instant.parse("2026-12-08T04:00:00Z"), Instant.parse("2026-12-08T04:16:57Z"), 1017L,
                    "Completed", false, null));
        }

        @Test
        @DisplayName("A failed manual job keeps the starter and the first error code")
        void failedManualJob_keepsStarterAndErrorCode() {
            // Arrange: a user triggered job that failed with an error.
            expectPage(JOBS_URL, page(null,
                    job("job-1", "Backup", INSTANCE_ID, "2026-12-08T04:00:00Z", "2026-12-08T04:01:00Z", "00:01:00",
                            "Failed", true, "UserErrorSomething")));

            // Act: list the jobs.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: manual and with the code.
            assertThat(result).isPresent();
            assertThat(result.get().get(0).userTriggered()).isTrue();
            assertThat(result.get().get(0).errorCode()).isEqualTo("UserErrorSomething");
        }

        @Test
        @DisplayName("An error code longer than the stored length is cut")
        void longErrorCode_isCut() {
            // Arrange: a job with a 300 character error code.
            String longCode = "E".repeat(300);
            expectPage(JOBS_URL, page(null,
                    job("job-1", "Backup", INSTANCE_ID, "2026-12-08T04:00:00Z", null, null, "Failed", false,
                            longCode)));

            // Act: list the jobs.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: the code is cut to 255.
            assertThat(result).isPresent();
            assertThat(result.get().get(0).errorCode()).hasSize(255);
        }

        @Test
        @DisplayName("A job still running has no end and no duration")
        void runningJob_hasNoEnd() {
            // Arrange: an in progress job without end time or duration.
            expectPage(JOBS_URL, page(null,
                    job("job-1", "Backup", INSTANCE_ID, "2026-12-08T04:00:00Z", null, null, "InProgress", false,
                            null)));

            // Act: list the jobs.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: end and duration are empty.
            assertThat(result).isPresent();
            assertThat(result.get().get(0).endTime()).isNull();
            assertThat(result.get().get(0).durationSeconds()).isNull();
        }

        @Test
        @DisplayName("Times and durations Azure writes unreadably are left empty")
        void unreadableValues_areLeftEmpty() {
            // Arrange: a job with values in no documented form.
            expectPage(JOBS_URL, page(null,
                    job("job-1", "Backup", INSTANCE_ID, "yesterday", "later", "long", "Completed", false, null)));

            // Act: list the jobs.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: the job is kept with the values empty.
            assertThat(result).isPresent();
            AzureBackupJobPayload payload = result.get().get(0);
            assertThat(payload.startTime()).isNull();
            assertThat(payload.endTime()).isNull();
            assertThat(payload.durationSeconds()).isNull();
        }

        @Test
        @DisplayName("The whole job history is read across pages before filtering")
        void twoPages_areFollowed() {
            // Arrange: the instance's jobs are on both pages.
            String nextUrl = JOBS_URL + "&%24skiptoken=p2";
            expectPage(JOBS_URL, page(nextUrl,
                    job("job-1", "Backup", INSTANCE_ID, "2026-12-08T04:00:00Z", null, null, "Completed", false,
                            null)));
            expectPage(nextUrl, page(null,
                    job("job-2", "Backup", INSTANCE_ID, "2026-12-07T04:00:00Z", null, null, "Completed", false,
                            null)));

            // Act: list the jobs.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: both jobs in Azure's order.
            assertThat(result).isPresent();
            assertThat(result.get()).extracting(AzureBackupJobPayload::name).containsExactly("job-1", "job-2");
            server.verify();
        }

        @Test
        @DisplayName("A vault Azure does not have reads as empty")
        void vaultNotFound_isEmpty() {
            // Arrange: Azure answers 404.
            expectStatus(JOBS_URL, HttpStatus.NOT_FOUND);

            // Act: list the jobs.
            Optional<List<AzureBackupJobPayload>> result = client.listBackupJobs(connection, vault(), INSTANCE_ID);

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("getBlobServiceProperties")
    class GetBlobServiceProperties {

        @Test
        @DisplayName("Versioning and the days of each recovery setting that is on are read")
        void settingsOn_giveDays() {
            // Arrange: every setting on.
            expectPage(BLOB_SERVICE_URL + STORAGE_VERSION, "{\"properties\":{\"isVersioningEnabled\":true,"
                    + "\"restorePolicy\":{\"enabled\":true,\"days\":6},"
                    + "\"deleteRetentionPolicy\":{\"enabled\":true,\"days\":7},"
                    + "\"containerDeleteRetentionPolicy\":{\"enabled\":true,\"days\":8}}}");

            // Act: read the blob service.
            Optional<AzureBlobServicePayload> result = client.getBlobServiceProperties(connection, storageAccount());

            // Assert: versioning on and the three day counts.
            assertThat(result).contains(new AzureBlobServicePayload(true, 6, 7, 8));
        }

        @Test
        @DisplayName("A setting that is off or absent reaches back no days")
        void settingsOffOrAbsent_giveNoDays() {
            // Arrange: restore off with days still written, delete retention absent.
            expectPage(BLOB_SERVICE_URL + STORAGE_VERSION, "{\"properties\":{\"restorePolicy\":{\"enabled\":false,"
                    + "\"days\":6},\"containerDeleteRetentionPolicy\":{\"enabled\":true,\"days\":8}}}");

            // Act: read the blob service.
            Optional<AzureBlobServicePayload> result = client.getBlobServiceProperties(connection, storageAccount());

            // Assert: versioning off and only the container days.
            assertThat(result).contains(new AzureBlobServicePayload(false, null, null, 8));
        }

        @Test
        @DisplayName("An answer without properties is refused")
        void withoutProperties_isRefused() {
            // Arrange: Azure answers an empty object.
            expectPage(BLOB_SERVICE_URL + STORAGE_VERSION, "{\"name\":\"default\"}");

            // Act: read the blob service.
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.getBlobServiceProperties(connection, storageAccount()));

            // Assert: the answer is refused.
            assertUnexpectedResponse(exception);
        }

        @Test
        @DisplayName("An account Azure does not have reads as empty")
        void notFound_isEmpty() {
            // Arrange: Azure answers 404.
            expectStatus(BLOB_SERVICE_URL + STORAGE_VERSION, HttpStatus.NOT_FOUND);

            // Act: read the blob service.
            Optional<AzureBlobServicePayload> result = client.getBlobServiceProperties(connection, storageAccount());

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("listBlobContainers")
    class ListBlobContainers {

        private static final String CONTAINERS_URL = BLOB_SERVICE_URL + "/containers" + STORAGE_VERSION;

        @Test
        @DisplayName("Existing containers are listed across pages; deleted and nameless ones are left out")
        void containers_areListedWithoutDeletedOnes() {
            // Arrange: two pages with a deleted container and a nameless item among them.
            String nextUrl = CONTAINERS_URL + "&%24skiptoken=p2";
            expectPage(CONTAINERS_URL, page(nextUrl,
                    "{\"name\":\"docs\",\"properties\":{\"deleted\":false}}",
                    "{\"name\":\"old\",\"properties\":{\"deleted\":true}}",
                    "{\"properties\":{}}"));
            expectPage(nextUrl, page(null, "{\"name\":\"media\"}"));

            // Act: list the containers.
            Optional<List<String>> result = client.listBlobContainers(connection, storageAccount());

            // Assert: the two that exist, in order.
            assertThat(result).contains(List.of("docs", "media"));
            server.verify();
        }

        @Test
        @DisplayName("An account Azure does not have reads as empty")
        void notFound_isEmpty() {
            // Arrange: Azure answers 404.
            expectStatus(CONTAINERS_URL, HttpStatus.NOT_FOUND);

            // Act: list the containers.
            Optional<List<String>> result = client.listBlobContainers(connection, storageAccount());

            // Assert: nothing is returned.
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("A next link to another host is refused")
        void nextLinkToAnotherHost_isRefused() {
            // Arrange: a first page whose next link leaves Resource Manager.
            expectPage(CONTAINERS_URL, page("https://evil.example/next"));

            // Act: list the containers.
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> client.listBlobContainers(connection, storageAccount()));

            // Assert: the link is refused.
            assertUnexpectedResponse(exception);
        }
    }
}
