package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Tells which kind of provider object a discovered asset is.
 *
 * Bigger picture:
 * Each type belongs to one source and has a fixed default category, which a new find gets until
 * its reviewer changes it; the Azure types found through Resource Graph carry the Azure resource
 * type they match, so the collector asks Resource Graph for exactly these types.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public enum ComplianceAssetResourceType {

    // A subscription, from Subscriptions - List.
    AZURE_SUBSCRIPTION(ComplianceAssetSource.AZURE, null, ComplianceAssetCategory.THIRD_PARTY_SERVICE),

    // An AKS cluster, from Resource Graph.
    AZURE_AKS_CLUSTER(ComplianceAssetSource.AZURE, "microsoft.containerservice/managedclusters",
            ComplianceAssetCategory.INFRASTRUCTURE),

    // A container registry, from Resource Graph.
    AZURE_CONTAINER_REGISTRY(ComplianceAssetSource.AZURE, "microsoft.containerregistry/registries",
            ComplianceAssetCategory.INFRASTRUCTURE),

    // A key vault, from Resource Graph.
    AZURE_KEY_VAULT(ComplianceAssetSource.AZURE, "microsoft.keyvault/vaults", ComplianceAssetCategory.INFRASTRUCTURE),

    // A PostgreSQL flexible server, from Resource Graph.
    AZURE_POSTGRESQL_SERVER(ComplianceAssetSource.AZURE, "microsoft.dbforpostgresql/flexibleservers",
            ComplianceAssetCategory.INFRASTRUCTURE),

    // A storage account, from Resource Graph.
    AZURE_STORAGE_ACCOUNT(ComplianceAssetSource.AZURE, "microsoft.storage/storageaccounts",
            ComplianceAssetCategory.INFRASTRUCTURE),

    // The organization that owns the installation's repositories.
    GITHUB_ORGANIZATION(ComplianceAssetSource.GITHUB, null, ComplianceAssetCategory.THIRD_PARTY_SERVICE),

    // A repository the GitHub App can read.
    GITHUB_REPOSITORY(ComplianceAssetSource.GITHUB, null, ComplianceAssetCategory.SOFTWARE),

    // A Mac that Ulak manages, matched by its serial number.
    ULAK_DEVICE(ComplianceAssetSource.ULAK, null, ComplianceAssetCategory.HARDWARE);

    // The source whose collector finds this type.
    private final ComplianceAssetSource source;

    // The lower-case Resource Graph type, or null for a type not found through Resource Graph.
    private final String azureResourceGraphType;

    // The category a new find of this type gets until its reviewer changes it.
    private final ComplianceAssetCategory defaultCategory;

    // Fixes the source, the Resource Graph type and the default category of a value.
    ComplianceAssetResourceType(ComplianceAssetSource source, String azureResourceGraphType,
                                ComplianceAssetCategory defaultCategory) {
        this.source = source;
        this.azureResourceGraphType = azureResourceGraphType;
        this.defaultCategory = defaultCategory;
    }

    /**
     * Purpose:
     * Returns the source that finds this type.
     *
     * Bigger picture:
     * The sync checks a find against the source it runs for.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the source
     */
    public ComplianceAssetSource getSource() {
        return source;
    }

    /**
     * Purpose:
     * Returns the lower-case Azure resource type that Resource Graph reports for this type.
     *
     * Bigger picture:
     * The Azure collector asks Resource Graph for every type that has one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the Azure type, or null for a type not found through Resource Graph
     */
    public String getAzureResourceGraphType() {
        return azureResourceGraphType;
    }

    /**
     * Purpose:
     * Returns the category a new find of this type gets.
     *
     * Bigger picture:
     * The record step sets it on a new find; a reviewer may change it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the default category
     */
    public ComplianceAssetCategory getDefaultCategory() {
        return defaultCategory;
    }

    /**
     * Purpose:
     * Finds the type that matches an Azure resource type, ignoring case.
     *
     * Bigger picture:
     * Azure does not always spell a type the same way, so the match ignores case.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param azureType the Azure resource type as Resource Graph reports it
     * @return the matching type, or null when none matches
     */
    public static ComplianceAssetResourceType fromAzureResourceGraphType(String azureType) {
        // A row without a type matches nothing.
        if (azureType == null) {
            return null;
        }
        // Look at every type for the one with this Resource Graph type.
        for (ComplianceAssetResourceType type : values()) {
            // Only a type found through Resource Graph can match, and the first match is the only one.
            if (type.azureResourceGraphType != null && type.azureResourceGraphType.equalsIgnoreCase(azureType)) {
                return type;
            }
        }
        return null;
    }
}
