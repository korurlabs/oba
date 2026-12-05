package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.constant.collector.ComplianceDiscoveryCollectorLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzureResourceInventoryPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Finds the organization's Azure subscriptions and the resources of the discovered types through
 * every CONNECTED connection. It needs only the Reader role each connection already has. Results
 * of all connections are merged by type and external id; a failing connection fails the whole run,
 * so a sync never mistakes one connection's outage for resources that are gone.
 */
@Component
@RequiredArgsConstructor
public class AzureDiscoveryCollector implements ComplianceDiscoveryCollector {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureDiscoveryCollector.class);

    private final AzureConnectionQueryService azureConnectionQueryService;
    private final AzureResourceManagerQueryService azureResourceManagerQueryService;
    private final LoggingService loggingService;

    @Override
    public ComplianceAssetSource source() {
        return ComplianceAssetSource.AZURE;
    }

    @Override
    public boolean isAvailable(UUID organizationId) {
        return !azureConnectionQueryService.listConnectedConnectionIds(organizationId).isEmpty();
    }

    @Override
    public List<UUID> listAvailableOrganizationIds() {
        return azureConnectionQueryService.listOrganizationIdsWithConnectedConnection();
    }

    @Override
    public ComplianceDiscoveryResult collect(UUID organizationId) {
        List<UUID> connectionIds = azureConnectionQueryService.listConnectedConnectionIds(organizationId);
        List<String> graphTypes = resourceGraphTypes();
        Map<String, ComplianceDiscoveredResource> merged = new LinkedHashMap<>();
        for (UUID connectionId : connectionIds) {
            AzureResourceInventoryPayload inventory =
                    azureResourceManagerQueryService.listResourceInventory(organizationId, connectionId, graphTypes);
            for (AzureSubscriptionPayload subscription : inventory.subscriptions()) {
                addIfAbsent(merged, toSubscription(subscription));
            }
            for (AzureGraphResourcePayload resource : inventory.resources()) {
                ComplianceAssetResourceType type =
                        ComplianceAssetResourceType.fromAzureResourceGraphType(resource.type());
                if (type == null) {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                            ComplianceDiscoveryCollectorLogConstant.AZURE_TYPE_UNKNOWN, connectionId);
                    continue;
                }
                addIfAbsent(merged, toResource(type, resource));
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceDiscoveryCollectorLogConstant.AZURE_COLLECTED,
                merged.size(), connectionIds.size(), organizationId);
        return new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.copyOf(merged.values()));
    }

    private static List<String> resourceGraphTypes() {
        List<String> types = new ArrayList<>();
        for (ComplianceAssetResourceType type : ComplianceAssetResourceType.values()) {
            if (type.getAzureResourceGraphType() != null) {
                types.add(type.getAzureResourceGraphType());
            }
        }
        return types;
    }

    private static void addIfAbsent(Map<String, ComplianceDiscoveredResource> merged,
                                    ComplianceDiscoveredResource resource) {
        String key = resource.resourceType().name() + ComplianceDiscoveryConstant.MERGE_KEY_SEPARATOR
                + resource.externalId();
        if (!merged.containsKey(key)) {
            merged.put(key, resource);
        }
    }

    private static ComplianceDiscoveredResource toSubscription(AzureSubscriptionPayload subscription) {
        String externalId = ComplianceDiscoveryConstant.AZURE_SUBSCRIPTION_EXTERNAL_ID_PREFIX
                + subscription.subscriptionId().toString().toLowerCase(Locale.ROOT);
        return new ComplianceDiscoveredResource(ComplianceAssetResourceType.AZURE_SUBSCRIPTION, externalId,
                subscription.displayName(), subscription.subscriptionId(), null, null, Map.of(),
                subscription.state());
    }

    /**
     * Azure resource ids are case-insensitive and Azure does not always spell one id the same way,
     * so the external id is lower-cased; the name and resource group keep Azure's spelling.
     */
    private static ComplianceDiscoveredResource toResource(ComplianceAssetResourceType type,
                                                           AzureGraphResourcePayload resource) {
        Map<String, String> tags = new LinkedHashMap<>();
        if (resource.tags() != null) {
            tags.putAll(resource.tags());
        }
        return new ComplianceDiscoveredResource(type, resource.id().toLowerCase(Locale.ROOT), resource.name(),
                resource.subscriptionId(), resource.resourceGroup(), resource.location(), tags, null);
    }
}
