package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzureResourceInventoryPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the Azure discovery: it runs for an organization with a connected Azure connection, asks Resource Graph for
 * exactly the five tracked resource types, turns subscriptions and resources into finds with lower-cased ids and
 * their tags, merges a resource that two connections both see, and fails the run when one connection fails.
 *
 * Bigger picture:
 * A find is matched to its stored asset by its external id, so the id must be the same on every run, whatever case
 * Azure returns it in and whichever connection reads it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Azure discovery")
class AzureDiscoveryCollectorUnitTest {

    // The subscription every test resource lives in, written in upper case as Azure may return it.
    private static final UUID SUBSCRIPTION_ID = UUID.fromString("291BBA3F-E0A5-47BC-A099-3BDCB2A50A05");

    // Lists the organization's connected Azure connections.
    private final AzureConnectionQueryService connectionQueryService = mock(AzureConnectionQueryService.class);

    // Reads the subscriptions and resources of one connection.
    private final AzureResourceManagerQueryService resourceManagerQueryService =
            mock(AzureResourceManagerQueryService.class);

    // The collector under test.
    private final AzureDiscoveryCollector collector = new AzureDiscoveryCollector(connectionQueryService,
            resourceManagerQueryService, mock(LoggingService.class));

    // The organization whose Azure estate is read.
    private final UUID organizationId = UUID.randomUUID();

    /**
     * Purpose:
     * Builds a Resource Graph row in the test subscription and group, with the given id, type and tags.
     *
     * Bigger picture:
     * Tests vary only what decides the find's id, type and tags.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param id   the Azure resource id
     * @param type the Resource Graph type
     * @param tags the resource tags
     * @return the Resource Graph row
     */
    private static AzureGraphResourcePayload anAzureResource(String id, String type, Map<String, String> tags) {
        return new AzureGraphResourcePayload(id, "example-prod-aks", type, "westeurope", "Example-Prod-RG",
                SUBSCRIPTION_ID, tags);
    }

    /**
     * Purpose:
     * Indexes the finds of a run by their external id, so a test can look one up.
     *
     * Bigger picture:
     * The run's order is not part of the Azure rules, the external id is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param discovery the finds of one run
     * @return the finds by external id
     */
    private static Map<String, ComplianceDiscoveredResource> findsByExternalId(ComplianceDiscoveryResult discovery) {
        Map<String, ComplianceDiscoveredResource> found = new LinkedHashMap<>();
        // Index every find of the run.
        for (ComplianceDiscoveredResource resource : discovery.resources()) {
            found.put(resource.externalId(), resource);
        }
        return found;
    }

    @Nested
    @DisplayName("Which provider the collector reads")
    class Source {

        @Test
        @DisplayName("The Azure collector reports its finds as Azure finds")
        void always_isAzure() {
            // Act and Assert: the collector names Azure as its source.
            assertThat(collector.source()).isEqualTo(ComplianceAssetSource.AZURE);
        }
    }

    @Nested
    @DisplayName("Whether Azure discovery can run for an organization")
    class IsAvailable {

        @Test
        @DisplayName("Azure discovery runs only for an organization with a connected Azure connection")
        void connectedConnection_makesItAvailable() {
            // Arrange: one organization has a connected connection, the other has none.
            UUID organizationWithoutConnection = UUID.randomUUID();
            when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(UUID.randomUUID()));
            when(connectionQueryService.listConnectedConnectionIds(organizationWithoutConnection)).thenReturn(List.of());

            // Act and Assert: only the connected organization can be discovered.
            assertThat(collector.isAvailable(organizationId)).isTrue();
            assertThat(collector.isAvailable(organizationWithoutConnection)).isFalse();
        }
    }

    @Nested
    @DisplayName("Reading the organization's Azure estate")
    class Collect {

        @Test
        @DisplayName("Resource Graph is asked once per connection for exactly the five tracked resource types")
        void oneConnection_asksForTheFiveTrackedTypes() {
            // Arrange: one connected connection, whose inventory call records the types it was asked for.
            UUID connectionId = UUID.randomUUID();
            when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(connectionId));
            List<List<String>> typesAsked = new ArrayList<>();
            when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(connectionId), anyList()))
                    .thenAnswer(invocation -> {
                        typesAsked.add(invocation.getArgument(2));
                        return new AzureResourceInventoryPayload(List.of(), List.of());
                    });

            // Act: the collector reads Azure.
            collector.collect(organizationId);

            // Assert: one call, for the five tracked types.
            assertThat(typesAsked).hasSize(1);
            assertThat(typesAsked.get(0)).containsExactlyInAnyOrder(
                    "microsoft.containerservice/managedclusters",
                    "microsoft.containerregistry/registries",
                    "microsoft.keyvault/vaults",
                    "microsoft.dbforpostgresql/flexibleservers",
                    "microsoft.storage/storageaccounts");
        }

        @Test
        @DisplayName("Subscriptions and resources become finds with lower-case ids, and a resource keeps its tags")
        void subscriptionAndCluster_becomeFindsWithLowerCaseIdsAndTags() {
            // Arrange: one connection that sees an enabled subscription and a tagged AKS cluster.
            UUID connectionId = UUID.randomUUID();
            String aksId = "/subscriptions/" + SUBSCRIPTION_ID + "/resourceGroups/Example-Prod-RG/providers/"
                    + "Microsoft.ContainerService/managedClusters/example-prod-aks";
            when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(connectionId));
            when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(connectionId), anyList()))
                    .thenReturn(new AzureResourceInventoryPayload(
                            List.of(new AzureSubscriptionPayload(SUBSCRIPTION_ID, "Example Production", "Enabled")),
                            List.of(anAzureResource(aksId, "microsoft.containerservice/managedclusters",
                                    Map.of("kazan-asset", "KAST-03")))));

            // Act: the collector reads Azure.
            ComplianceDiscoveryResult azureDiscovery = collector.collect(organizationId);

            // Assert: the run is an Azure run.
            assertThat(azureDiscovery.source()).isEqualTo(ComplianceAssetSource.AZURE);
            // Assert: the subscription is found under its lower-case id, with its name and state and no region.
            Map<String, ComplianceDiscoveredResource> found = findsByExternalId(azureDiscovery);
            ComplianceDiscoveredResource subscription =
                    found.get("/subscriptions/291bba3f-e0a5-47bc-a099-3bdcb2a50a05");
            assertThat(subscription.resourceType()).isEqualTo(ComplianceAssetResourceType.AZURE_SUBSCRIPTION);
            assertThat(subscription.resourceName()).isEqualTo("Example Production");
            assertThat(subscription.detail()).isEqualTo("Enabled");
            assertThat(subscription.region()).isNull();
            // Assert: the cluster is found under its lower-case id, with its group, region, subscription and tags.
            ComplianceDiscoveredResource aks = found.get(aksId.toLowerCase(Locale.ROOT));
            assertThat(aks.resourceType()).isEqualTo(ComplianceAssetResourceType.AZURE_AKS_CLUSTER);
            assertThat(aks.resourceGroup()).isEqualTo("Example-Prod-RG");
            assertThat(aks.region()).isEqualTo("westeurope");
            assertThat(aks.subscriptionId()).isEqualTo(SUBSCRIPTION_ID);
            assertThat(aks.tags()).containsEntry("kazan-asset", "KAST-03");
        }

        @Test
        @DisplayName("A resource two connections both see, in any case, is one find")
        void sameResourceThroughTwoConnections_isOneFind() {
            // Arrange: two connections that see the same subscription and key vault, the second in upper case.
            UUID firstConnection = UUID.randomUUID();
            UUID secondConnection = UUID.randomUUID();
            String vaultId = "/subscriptions/" + SUBSCRIPTION_ID + "/resourceGroups/rg/providers/Microsoft.KeyVault/vaults/kv";
            when(connectionQueryService.listConnectedConnectionIds(organizationId))
                    .thenReturn(List.of(firstConnection, secondConnection));
            when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(firstConnection), anyList()))
                    .thenReturn(new AzureResourceInventoryPayload(
                            List.of(new AzureSubscriptionPayload(SUBSCRIPTION_ID, "Production", "Enabled")),
                            List.of(anAzureResource(vaultId, "microsoft.keyvault/vaults", Map.of()))));
            when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(secondConnection), anyList()))
                    .thenReturn(new AzureResourceInventoryPayload(
                            List.of(new AzureSubscriptionPayload(SUBSCRIPTION_ID, "Production", "Enabled")),
                            List.of(anAzureResource(vaultId.toUpperCase(Locale.ROOT), "Microsoft.KeyVault/Vaults",
                                    Map.of()))));

            // Act: the collector reads Azure.
            ComplianceDiscoveryResult azureDiscovery = collector.collect(organizationId);

            // Assert: one subscription and one key vault.
            assertThat(azureDiscovery.resources()).hasSize(2);
        }

        @Test
        @DisplayName("When one connection fails, the whole run fails, so no asset is marked missing by mistake")
        void oneConnectionFails_failsTheRun() {
            // Arrange: the first connection answers, the second is refused by Azure.
            UUID firstConnection = UUID.randomUUID();
            UUID secondConnection = UUID.randomUUID();
            when(connectionQueryService.listConnectedConnectionIds(organizationId))
                    .thenReturn(List.of(firstConnection, secondConnection));
            when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(firstConnection), anyList()))
                    .thenReturn(new AzureResourceInventoryPayload(List.of(), List.of()));
            when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(secondConnection), any()))
                    .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

            // Act and Assert: the run fails with the provider error.
            assertThrows(BadGatewayException.class, () -> collector.collect(organizationId));
        }
    }
}
