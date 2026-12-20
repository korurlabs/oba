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
 * Purpose:
 * Finds the organization's Azure subscriptions and the resources of the discovered types through
 * every CONNECTED connection, for the discovery sync of {@link ComplianceAssetSource#AZURE}.
 *
 * Bigger picture:
 * It needs only the Reader role each connection already has. The finds of all connections are
 * merged by type and external id, so a subscription that two connections see becomes one find. A
 * failing connection fails the whole run, so a sync never mistakes one connection's outage for
 * resources that are gone.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class AzureDiscoveryCollector implements ComplianceDiscoveryCollector {

    // Tags every log line of this collector with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureDiscoveryCollector.class);

    // Lists the organization's connected Azure connections.
    private final AzureConnectionQueryService azureConnectionQueryService;

    // Reads the subscriptions and resources one connection can see.
    private final AzureResourceManagerQueryService azureResourceManagerQueryService;

    // Records unknown resource types and the size of each run.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Names the source this collector reads.
     *
     * Bigger picture:
     * The sync picks the collector of a source by this value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return {@link ComplianceAssetSource#AZURE}
     */
    @Override
    public ComplianceAssetSource source() {
        return ComplianceAssetSource.AZURE;
    }

    /**
     * Purpose:
     * Tells whether the organization has at least one CONNECTED Azure connection.
     *
     * Bigger picture:
     * The sources list and a manual sync offer Azure only when this is true.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @return true when a connection can be read
     */
    @Override
    public boolean isAvailable(UUID organizationId) {
        return !azureConnectionQueryService.listConnectedConnectionIds(organizationId).isEmpty();
    }

    /**
     * Purpose:
     * Lists every organization with a CONNECTED Azure connection.
     *
     * Bigger picture:
     * The daily job syncs Azure for exactly these organizations.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the organization IDs, each once
     */
    @Override
    public List<UUID> listAvailableOrganizationIds() {
        return azureConnectionQueryService.listOrganizationIdsWithConnectedConnection();
    }

    /**
     * Purpose:
     * Reads every subscription and every resource of a discovered type that the organization's
     * Azure connections can see.
     *
     * Bigger picture:
     * Each connection is read in turn; the first find of a type and external id wins, so the
     * result holds each Azure object once. A resource whose type Oba does not know is skipped with
     * a warning. Any failure of a connection propagates, so the result is complete or absent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization, for which {@link #isAvailable} is true
     * @return every subscription and resource found
     */
    @Override
    public ComplianceDiscoveryResult collect(UUID organizationId) {
        // The connections to read; each may see other subscriptions.
        List<UUID> connectionIds = azureConnectionQueryService.listConnectedConnectionIds(organizationId);
        // Ask Resource Graph only for the types Oba keeps as assets.
        List<String> graphTypes = resourceGraphTypes();
        // The finds of every connection, by type and external id, in the order they were read.
        Map<String, ComplianceDiscoveredResource> merged = new LinkedHashMap<>();
        // Read every connection, so the result covers all subscriptions the organization connected.
        for (UUID connectionId : connectionIds) {
            AzureResourceInventoryPayload inventory =
                    azureResourceManagerQueryService.listResourceInventory(organizationId, connectionId, graphTypes);
            // Each subscription the connection sees is an asset of its own.
            for (AzureSubscriptionPayload subscription : inventory.subscriptions()) {
                addIfAbsent(merged, describeTheSubscription(subscription));
            }
            // Each resource of a discovered type is an asset too.
            for (AzureGraphResourcePayload resource : inventory.resources()) {
                ComplianceAssetResourceType type =
                        ComplianceAssetResourceType.fromAzureResourceGraphType(resource.type());
                // A type Oba does not map is skipped with a warning, so one odd row never fails the run.
                if (type == null) {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                            ComplianceDiscoveryCollectorLogConstant.AZURE_TYPE_UNKNOWN, connectionId);
                    // Go on with the next resource; this one has no asset type.
                    continue;
                }
                addIfAbsent(merged, describeTheResource(type, resource));
            }
        }
        // Record how much the run found, to explain a sync that adds less than expected.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceDiscoveryCollectorLogConstant.AZURE_COLLECTED,
                merged.size(), connectionIds.size(), organizationId);
        return new ComplianceDiscoveryResult(ComplianceAssetSource.AZURE, List.copyOf(merged.values()));
    }

    /**
     * Purpose:
     * Lists the Resource Graph types of every resource type Oba discovers in Azure.
     *
     * Bigger picture:
     * The query asks only for these types, so Azure never sends rows that would be dropped.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the lower-case Resource Graph types
     */
    private static List<String> resourceGraphTypes() {
        List<String> types = new ArrayList<>();
        // Look at every asset resource type Oba knows.
        for (ComplianceAssetResourceType type : ComplianceAssetResourceType.values()) {
            // Only a type with a Resource Graph type comes from a Resource Graph query; the others are not Azure resources.
            if (type.getAzureResourceGraphType() != null) {
                types.add(type.getAzureResourceGraphType());
            }
        }
        return types;
    }

    /**
     * Purpose:
     * Adds the find unless one with the same type and external id is already there.
     *
     * Bigger picture:
     * Two connections can see the same subscription; the first find is kept, so the result holds
     * each Azure object once and the record step never inserts it twice.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param merged   the finds so far, changed in place
     * @param resource the find to add
     */
    private static void addIfAbsent(Map<String, ComplianceDiscoveredResource> merged,
                                    ComplianceDiscoveredResource resource) {
        String key = resource.resourceType().name() + ComplianceDiscoveryConstant.MERGE_KEY_SEPARATOR
                + resource.externalId();
        // Keep the first find of a key; a later one is the same Azure object seen again.
        if (!merged.containsKey(key)) {
            merged.put(key, resource);
        }
    }

    /**
     * Purpose:
     * Describes an Azure subscription as a find.
     *
     * Bigger picture:
     * The external id is the subscription id in lower case behind a prefix, so a subscription
     * never matches a resource id; its state goes into the detail the reviewer sees.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param subscription the subscription Azure listed
     * @return the find of the subscription
     */
    private static ComplianceDiscoveredResource describeTheSubscription(AzureSubscriptionPayload subscription) {
        String externalId = ComplianceDiscoveryConstant.AZURE_SUBSCRIPTION_EXTERNAL_ID_PREFIX
                + subscription.subscriptionId().toString().toLowerCase(Locale.ROOT);
        return new ComplianceDiscoveredResource(ComplianceAssetResourceType.AZURE_SUBSCRIPTION, externalId,
                subscription.displayName(), subscription.subscriptionId(), null, null, Map.of(),
                subscription.state(), null);
    }

    /**
     * Purpose:
     * Describes an Azure resource of a discovered type as a find.
     *
     * Bigger picture:
     * Azure resource ids are case-insensitive and Azure does not always spell one id the same way,
     * so the external id is lower-cased; the name and resource group keep Azure's spelling.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param type     the asset resource type of the row
     * @param resource the Resource Graph row
     * @return the find of the resource
     */
    private static ComplianceDiscoveredResource describeTheResource(ComplianceAssetResourceType type,
                                                                    AzureGraphResourcePayload resource) {
        Map<String, String> tags = new LinkedHashMap<>();
        // A resource without tags keeps an empty map, so the stored tags are never null.
        if (resource.tags() != null) {
            tags.putAll(resource.tags());
        }
        return new ComplianceDiscoveredResource(type, resource.id().toLowerCase(Locale.ROOT), resource.name(),
                resource.subscriptionId(), resource.resourceGroup(), resource.location(), tags, null,
                null);
    }
}
