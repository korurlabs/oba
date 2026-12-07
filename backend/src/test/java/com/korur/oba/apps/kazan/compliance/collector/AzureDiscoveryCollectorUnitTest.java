package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AzureDiscoveryCollectorUnitTest {

    private static final UUID SUBSCRIPTION_ID = UUID.fromString("291BBA3F-E0A5-47BC-A099-3BDCB2A50A05");

    private final AzureConnectionQueryService connectionQueryService = mock(AzureConnectionQueryService.class);
    private final AzureResourceManagerQueryService resourceManagerQueryService =
            mock(AzureResourceManagerQueryService.class);
    private final AzureDiscoveryCollector collector = new AzureDiscoveryCollector(connectionQueryService,
            resourceManagerQueryService, mock(LoggingService.class));

    private final UUID organizationId = UUID.randomUUID();

    private static AzureGraphResourcePayload resource(String id, String type, Map<String, String> tags) {
        return new AzureGraphResourcePayload(id, "example-prod-aks", type, "westeurope", "Example-Prod-RG",
                SUBSCRIPTION_ID, tags);
    }

    private static Map<String, ComplianceDiscoveredResource> byExternalId(ComplianceDiscoveryResult result) {
        Map<String, ComplianceDiscoveredResource> found = new LinkedHashMap<>();
        for (ComplianceDiscoveredResource resource : result.resources()) {
            found.put(resource.externalId(), resource);
        }
        return found;
    }

    @Test
    void source_isAzure() {
        assertThat(collector.source()).isEqualTo(ComplianceAssetSource.AZURE);
    }

    @Test
    void isAvailable_followsTheConnectedConnections() {
        UUID other = UUID.randomUUID();
        when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(UUID.randomUUID()));
        when(connectionQueryService.listConnectedConnectionIds(other)).thenReturn(List.of());

        assertThat(collector.isAvailable(organizationId)).isTrue();
        assertThat(collector.isAvailable(other)).isFalse();
    }

    @Test
    void collect_asksForExactlyTheFiveResourceGraphTypes() {
        UUID connectionId = UUID.randomUUID();
        when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(connectionId));
        List<List<String>> asked = new ArrayList<>();
        when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(connectionId), anyList()))
                .thenAnswer(invocation -> {
                    asked.add(invocation.getArgument(2));
                    return new AzureResourceInventoryPayload(List.of(), List.of());
                });

        collector.collect(organizationId);

        assertThat(asked).hasSize(1);
        assertThat(asked.get(0)).containsExactlyInAnyOrder(
                "microsoft.containerservice/managedclusters",
                "microsoft.containerregistry/registries",
                "microsoft.keyvault/vaults",
                "microsoft.dbforpostgresql/flexibleservers",
                "microsoft.storage/storageaccounts");
    }

    @Test
    void collect_mapsSubscriptionsAndResourcesWithLowerCasedIdsAndKeepsTags() {
        UUID connectionId = UUID.randomUUID();
        String aksId = "/subscriptions/" + SUBSCRIPTION_ID + "/resourceGroups/Example-Prod-RG/providers/"
                + "Microsoft.ContainerService/managedClusters/example-prod-aks";
        when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(connectionId));
        when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(connectionId), anyList()))
                .thenReturn(new AzureResourceInventoryPayload(
                        List.of(new AzureSubscriptionPayload(SUBSCRIPTION_ID, "Example Production", "Enabled")),
                        List.of(resource(aksId, "microsoft.containerservice/managedclusters",
                                Map.of("kazan-asset", "KAST-03")))));

        ComplianceDiscoveryResult result = collector.collect(organizationId);

        assertThat(result.source()).isEqualTo(ComplianceAssetSource.AZURE);
        Map<String, ComplianceDiscoveredResource> found = byExternalId(result);
        ComplianceDiscoveredResource subscription =
                found.get("/subscriptions/291bba3f-e0a5-47bc-a099-3bdcb2a50a05");
        assertThat(subscription.resourceType()).isEqualTo(ComplianceAssetResourceType.AZURE_SUBSCRIPTION);
        assertThat(subscription.resourceName()).isEqualTo("Example Production");
        assertThat(subscription.detail()).isEqualTo("Enabled");
        assertThat(subscription.region()).isNull();
        ComplianceDiscoveredResource aks = found.get(aksId.toLowerCase(Locale.ROOT));
        assertThat(aks.resourceType()).isEqualTo(ComplianceAssetResourceType.AZURE_AKS_CLUSTER);
        assertThat(aks.resourceGroup()).isEqualTo("Example-Prod-RG");
        assertThat(aks.region()).isEqualTo("westeurope");
        assertThat(aks.subscriptionId()).isEqualTo(SUBSCRIPTION_ID);
        assertThat(aks.tags()).containsEntry("kazan-asset", "KAST-03");
    }

    @Test
    void collect_mixedCaseDuplicatesAcrossTwoConnections_areMergedOnce() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String vaultId = "/subscriptions/" + SUBSCRIPTION_ID + "/resourceGroups/rg/providers/Microsoft.KeyVault/vaults/kv";
        when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(first, second));
        when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(first), anyList()))
                .thenReturn(new AzureResourceInventoryPayload(
                        List.of(new AzureSubscriptionPayload(SUBSCRIPTION_ID, "Production", "Enabled")),
                        List.of(resource(vaultId, "microsoft.keyvault/vaults", Map.of()))));
        when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(second), anyList()))
                .thenReturn(new AzureResourceInventoryPayload(
                        List.of(new AzureSubscriptionPayload(SUBSCRIPTION_ID, "Production", "Enabled")),
                        List.of(resource(vaultId.toUpperCase(Locale.ROOT), "Microsoft.KeyVault/Vaults",
                                Map.of()))));

        ComplianceDiscoveryResult result = collector.collect(organizationId);

        assertThat(result.resources()).hasSize(2);
    }

    @Test
    void collect_oneConnectionFailing_failsTheWholeRun() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(connectionQueryService.listConnectedConnectionIds(organizationId)).thenReturn(List.of(first, second));
        when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(first), anyList()))
                .thenReturn(new AzureResourceInventoryPayload(List.of(), List.of()));
        when(resourceManagerQueryService.listResourceInventory(eq(organizationId), eq(second), any()))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

        assertThrows(BadGatewayException.class, () -> collector.collect(organizationId));
    }
}
