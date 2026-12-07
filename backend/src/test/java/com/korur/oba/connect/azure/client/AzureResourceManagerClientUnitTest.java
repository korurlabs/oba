package com.korur.oba.connect.azure.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party
import org.hamcrest.Matchers;

// 3. Java SDK
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.mapper.AzureResourceManagerPayloadMapperImpl;
import com.korur.oba.connect.azure.mock_data.AzureConnectionMocks;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AzureResourceManagerClientUnitTest {

    private static final String BACKUPS_NEXT_URL = AzureConnectionMocks.POSTGRES_BACKUPS_URL + "&%24skiptoken=page2";
    private static final String NEXT_URL =
            "https://management.azure.com/subscriptions?api-version=2022-12-01&%24skiptoken=page2";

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

    private ApplicationException listFails() {
        return assertThrows(ApplicationException.class, () -> client.listSubscriptions(connection));
    }

    @Test
    void listSubscriptions_twoPages_followsTheNextLinkAndMapsEveryItem() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        expectPage(AzureConnectionMocks.SUBSCRIPTIONS_URL, AzureConnectionMocks.subscriptionPage(NEXT_URL,
                AzureConnectionMocks.subscription(first, "Production", "Enabled")));
        expectPage(NEXT_URL, AzureConnectionMocks.subscriptionPage(null,
                AzureConnectionMocks.subscription(second, "Staging", "Warned")));

        List<AzureSubscriptionPayload> result = client.listSubscriptions(connection);

        assertThat(result).containsExactly(
                new AzureSubscriptionPayload(first, "Production", "Enabled"),
                new AzureSubscriptionPayload(second, "Staging", "Warned"));
        server.verify();
    }

    @Test
    void listSubscriptions_none_isEmpty() {
        expectPage(AzureConnectionMocks.SUBSCRIPTIONS_URL, AzureConnectionMocks.subscriptionPage(null));

        assertThat(client.listSubscriptions(connection)).isEmpty();
    }

    @Test
    void listSubscriptions_itemWithoutState_isLeftOut() {
        UUID kept = UUID.randomUUID();
        expectPage(AzureConnectionMocks.SUBSCRIPTIONS_URL, AzureConnectionMocks.subscriptionPage(null,
                "{\"subscriptionId\":\"" + UUID.randomUUID() + "\",\"displayName\":\"No state\"}",
                AzureConnectionMocks.subscription(kept, "Production", "Enabled")));

        assertThat(client.listSubscriptions(connection))
                .containsExactly(new AzureSubscriptionPayload(kept, "Production", "Enabled"));
    }

    @Test
    void listSubscriptions_nextLinkToAnotherHost_isRefusedWithoutSendingTheToken() {
        expectPage(AzureConnectionMocks.SUBSCRIPTIONS_URL,
                AzureConnectionMocks.subscriptionPage("https://evil.example/subscriptions"));

        ApplicationException exception = listFails();

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
        server.verify();
    }

    @Test
    void listSubscriptions_forbidden_isCredentialsRefused() {
        server.expect(requestTo(AzureConnectionMocks.SUBSCRIPTIONS_URL))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"AuthorizationFailed\",\"message\":\"secret detail\"}}"));

        assertThat(listFails().getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
    }

    @Test
    void listSubscriptions_tooManyRequests_isRateLimited() {
        server.expect(requestTo(AzureConnectionMocks.SUBSCRIPTIONS_URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThat(listFails().getErrorCode()).isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_RATE_LIMITED.getCode());
    }

    @Test
    void listSubscriptions_notFound_isUnexpectedResponse() {
        server.expect(requestTo(AzureConnectionMocks.SUBSCRIPTIONS_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(listFails().getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
    }

    @Test
    void listSubscriptions_unreadableBody_isUnexpectedResponse() {
        expectPage(AzureConnectionMocks.SUBSCRIPTIONS_URL, "{\"value\":[{\"subscriptionId\":\"not-a-uuid\"}]}");

        assertThat(listFails().getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
    }

    @Test
    void listSubscriptions_noAnswer_isUnreachable() {
        server.expect(requestTo(AzureConnectionMocks.SUBSCRIPTIONS_URL)).andRespond(request -> {
            throw new IOException("Connection reset");
        });

        assertThat(listFails().getErrorCode()).isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE.getCode());
    }

    @Test
    void listSubscriptions_redirect_isUnexpectedResponseAndNotFollowed() {
        server.expect(requestTo(AzureConnectionMocks.SUBSCRIPTIONS_URL))
                .andRespond(withStatus(HttpStatus.FOUND).location(URI.create("https://evil.example/subscriptions"))
                        .contentType(MediaType.APPLICATION_JSON).body(AzureConnectionMocks.subscriptionPage(null)));

        assertThat(listFails().getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
        server.verify();
    }

    @Test
    void getPostgresFlexibleServer_backupSettings_areMapped() {
        expectPage(AzureConnectionMocks.POSTGRES_SERVER_URL, AzureConnectionMocks.postgresServerBody(
                "{\"backupRetentionDays\":14,\"immutableBackup\":\"Enabled\","
                        + "\"earliestRestoreDate\":\"2025-06-01T18:35:22.123456Z\",\"geoRedundantBackup\":\"Enabled\"}"));

        Optional<AzurePostgresServerPayload> result =
                client.getPostgresFlexibleServer(connection, AzureConnectionMocks.postgresServer());

        assertThat(result).contains(new AzurePostgresServerPayload(14, true,
                Instant.parse("2025-06-01T18:35:22.123456Z")));
        server.verify();
    }

    @Test
    void getPostgresFlexibleServer_geoDisabledWithoutRestoreDate_isFalseAndNull() {
        expectPage(AzureConnectionMocks.POSTGRES_SERVER_URL, AzureConnectionMocks.postgresServerBody(
                "{\"backupRetentionDays\":7,\"geoRedundantBackup\":\"Disabled\"}"));

        assertThat(client.getPostgresFlexibleServer(connection, AzureConnectionMocks.postgresServer()))
                .contains(new AzurePostgresServerPayload(7, false, null));
    }

    @Test
    void getPostgresFlexibleServer_withoutBackupSettings_isUnexpectedResponse() {
        expectPage(AzureConnectionMocks.POSTGRES_SERVER_URL, AzureConnectionMocks.postgresServerBody(null));

        ApplicationException exception = assertThrows(ApplicationException.class,
                () -> client.getPostgresFlexibleServer(connection, AzureConnectionMocks.postgresServer()));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
    }

    @Test
    void getPostgresFlexibleServer_notFound_isEmpty() {
        server.expect(requestTo(AzureConnectionMocks.POSTGRES_SERVER_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.getPostgresFlexibleServer(connection, AzureConnectionMocks.postgresServer())).isEmpty();
    }

    @Test
    void getPostgresFlexibleServer_resourceGroupWithParentheses_isEncodedSegmentBySegment() {
        AzureResourceId resource = new AzureResourceId(AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID, "rg (prod)",
                "Microsoft.DBforPostgreSQL", "flexibleServers", "pg-main", null);
        expectPage("https://management.azure.com/subscriptions/" + AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID
                        + "/resourceGroups/rg%20(prod)/providers/Microsoft.DBforPostgreSQL/flexibleServers/pg-main"
                        + "?api-version=2026-10-01",
                AzureConnectionMocks.postgresServerBody("{\"backupRetentionDays\":7}"));

        assertThat(client.getPostgresFlexibleServer(connection, resource)).isPresent();
        server.verify();
    }

    @Test
    void listPostgresFlexibleBackups_twoPages_followsTheNextLinkAndLeavesOutIncompleteItems() {
        expectPage(AzureConnectionMocks.POSTGRES_BACKUPS_URL, AzureConnectionMocks.postgresBackupPage(BACKUPS_NEXT_URL,
                AzureConnectionMocks.postgresBackup("backup_1", "Full", "2025-06-01T14:30:22.123456+00:00"),
                "{\"name\":\"in-progress\",\"properties\":{\"backupType\":\"Full\"}}"));
        expectPage(BACKUPS_NEXT_URL, AzureConnectionMocks.postgresBackupPage(null,
                AzureConnectionMocks.postgresBackup("ondemand-1", "Customer On-Demand", "2025-06-01T18:30:22Z")));

        Optional<List<AzurePostgresBackupPayload>> result =
                client.listPostgresFlexibleBackups(connection, AzureConnectionMocks.postgresServer());

        assertThat(result).isPresent();
        assertThat(result.get()).containsExactly(
                new AzurePostgresBackupPayload("backup_1", "Full", Instant.parse("2025-06-01T14:30:22.123456Z")),
                new AzurePostgresBackupPayload("ondemand-1", "Customer On-Demand",
                        Instant.parse("2025-06-01T18:30:22Z")));
        server.verify();
    }

    @Test
    void listPostgresFlexibleBackups_none_isEmptyList() {
        expectPage(AzureConnectionMocks.POSTGRES_BACKUPS_URL, AzureConnectionMocks.postgresBackupPage(null));

        assertThat(client.listPostgresFlexibleBackups(connection, AzureConnectionMocks.postgresServer()))
                .contains(List.of());
    }

    @Test
    void listPostgresFlexibleBackups_serverNotFound_isEmpty() {
        server.expect(requestTo(AzureConnectionMocks.POSTGRES_BACKUPS_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.listPostgresFlexibleBackups(connection, AzureConnectionMocks.postgresServer())).isEmpty();
    }

    @Test
    void listPostgresFlexibleBackups_nextLinkToAnotherHost_isRefused() {
        expectPage(AzureConnectionMocks.POSTGRES_BACKUPS_URL,
                AzureConnectionMocks.postgresBackupPage("https://evil.example/backups"));

        ApplicationException exception = assertThrows(ApplicationException.class,
                () -> client.listPostgresFlexibleBackups(connection, AzureConnectionMocks.postgresServer()));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
        server.verify();
    }

    @Test
    void listPostgresFlexibleBackups_forbidden_isCredentialsRefused() {
        server.expect(requestTo(AzureConnectionMocks.POSTGRES_BACKUPS_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        ApplicationException exception = assertThrows(ApplicationException.class,
                () -> client.listPostgresFlexibleBackups(connection, AzureConnectionMocks.postgresServer()));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
    }

    private static final String GRAPH_URL =
            "https://management.azure.com/providers/Microsoft.ResourceGraph/resources?api-version=2024-04-01";
    private static final List<String> VAULT_TYPES = List.of("microsoft.keyvault/vaults");

    private static String graphRow(String id, String name, String subscriptionId, String tags) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"type\":\"microsoft.keyvault/vaults\","
                + "\"location\":\"westeurope\",\"resourceGroup\":\"Example-Prod-RG\",\"subscriptionId\":\""
                + subscriptionId + "\",\"tags\":" + tags + "}";
    }

    private static String graphPage(String skipToken, String truncated, String... rows) {
        StringBuilder page = new StringBuilder("{\"totalRecords\":2,\"count\":1,\"resultTruncated\":\"")
                .append(truncated).append("\"");
        if (skipToken != null) {
            page.append(",\"$skipToken\":\"").append(skipToken).append("\"");
        }
        return page.append(",\"data\":[").append(String.join(",", rows)).append("]}").toString();
    }

    @Test
    void listResources_twoPages_followsTheSkipTokenAndKeepsTags() {
        UUID subscription = AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID;
        server.expect(requestTo(GRAPH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + AzureConnectionMocks.TOKEN))
                .andExpect(jsonPath("$.subscriptions[0]").value(subscription.toString()))
                .andExpect(jsonPath("$.query").value(Matchers.containsString(
                        "where type in~ ('microsoft.keyvault/vaults')")))
                .andExpect(jsonPath("$.options['$top']").value(1000))
                .andExpect(jsonPath("$.options.resultFormat").value("objectArray"))
                .andExpect(jsonPath("$.options['$skipToken']").doesNotExist())
                .andRespond(withSuccess(graphPage("page2", "false",
                        graphRow("/subscriptions/" + subscription + "/resourceGroups/Example-Prod-RG/providers/"
                                + "Microsoft.KeyVault/vaults/example-app-kv", "example-app-kv", subscription.toString(),
                                "{\"kazan-asset\":\"KAST-11\"}")), MediaType.APPLICATION_JSON));
        server.expect(requestTo(GRAPH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.options['$skipToken']").value("page2"))
                .andRespond(withSuccess(graphPage(null, "false",
                        graphRow("/subscriptions/" + subscription + "/resourceGroups/Example-Prod-RG/providers/"
                                + "Microsoft.KeyVault/vaults/example-prod-kv", "example-prod-kv",
                                subscription.toString(), "null")), MediaType.APPLICATION_JSON));

        List<AzureGraphResourcePayload> result = client.listResources(connection, List.of(subscription), VAULT_TYPES);

        assertThat(result).extracting(AzureGraphResourcePayload::name).containsExactly("example-app-kv", "example-prod-kv");
        assertThat(result.get(0).tags()).containsEntry("kazan-asset", "KAST-11");
        assertThat(result.get(0).resourceGroup()).isEqualTo("Example-Prod-RG");
        assertThat(result.get(0).location()).isEqualTo("westeurope");
        assertThat(result.get(0).subscriptionId()).isEqualTo(subscription);
        assertThat(result.get(1).tags()).isEmpty();
        server.verify();
    }

    @Test
    void listResources_rowWithoutValidSubscription_isLeftOut() {
        UUID subscription = AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID;
        server.expect(requestTo(GRAPH_URL)).andRespond(withSuccess(graphPage(null, "false",
                graphRow("/subscriptions/x/vaults/broken", "broken", "not-a-uuid", "null"),
                graphRow("/subscriptions/" + subscription + "/vaults/kept", "kept", subscription.toString(), "null")),
                MediaType.APPLICATION_JSON));

        List<AzureGraphResourcePayload> result = client.listResources(connection, List.of(subscription), VAULT_TYPES);

        assertThat(result).extracting(AzureGraphResourcePayload::name).containsExactly("kept");
    }

    @Test
    void listResources_truncatedWithoutSkipToken_isRefused() {
        server.expect(requestTo(GRAPH_URL)).andRespond(withSuccess(graphPage(null, "true"),
                MediaType.APPLICATION_JSON));

        ApplicationException exception = assertThrows(ApplicationException.class,
                () -> client.listResources(connection, List.of(UUID.randomUUID()), VAULT_TYPES));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
    }

    @Test
    void listResources_forbidden_isCredentialsRefused() {
        server.expect(requestTo(GRAPH_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        ApplicationException exception = assertThrows(ApplicationException.class,
                () -> client.listResources(connection, List.of(UUID.randomUUID()), VAULT_TYPES));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
    }

    @Test
    void listResources_typeThatCouldChangeTheQuery_isRefusedWithoutACall() {
        List<UUID> subscriptions = List.of(UUID.randomUUID());
        List<String> types = List.of("microsoft.keyvault/vaults') | project secrets //");

        assertThrows(IllegalArgumentException.class, () -> client.listResources(connection, subscriptions, types));

        server.verify();
    }
}
