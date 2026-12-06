package com.korur.oba.apps.kazan.compliance.enums;

/**
 * The kind of provider object a discovered asset is. Each type belongs to one source and has a
 * fixed default category, which a new find gets until its reviewer changes it; the Azure types
 * found through Resource Graph carry the Azure resource type they match.
 */
public enum ComplianceAssetResourceType {

    // A subscription, from Subscriptions - List.
    AZURE_SUBSCRIPTION(ComplianceAssetSource.AZURE, null, ComplianceAssetCategory.THIRD_PARTY_SERVICE),

    AZURE_AKS_CLUSTER(ComplianceAssetSource.AZURE, "microsoft.containerservice/managedclusters",
            ComplianceAssetCategory.INFRASTRUCTURE),

    AZURE_CONTAINER_REGISTRY(ComplianceAssetSource.AZURE, "microsoft.containerregistry/registries",
            ComplianceAssetCategory.INFRASTRUCTURE),

    AZURE_KEY_VAULT(ComplianceAssetSource.AZURE, "microsoft.keyvault/vaults", ComplianceAssetCategory.INFRASTRUCTURE),

    AZURE_POSTGRESQL_SERVER(ComplianceAssetSource.AZURE, "microsoft.dbforpostgresql/flexibleservers",
            ComplianceAssetCategory.INFRASTRUCTURE),

    AZURE_STORAGE_ACCOUNT(ComplianceAssetSource.AZURE, "microsoft.storage/storageaccounts",
            ComplianceAssetCategory.INFRASTRUCTURE),

    // The organization that owns the installation's repositories.
    GITHUB_ORGANIZATION(ComplianceAssetSource.GITHUB, null, ComplianceAssetCategory.THIRD_PARTY_SERVICE),

    // A repository the GitHub App can read.
    GITHUB_REPOSITORY(ComplianceAssetSource.GITHUB, null, ComplianceAssetCategory.SOFTWARE);

    private final ComplianceAssetSource source;
    private final String azureResourceGraphType;
    private final ComplianceAssetCategory defaultCategory;

    ComplianceAssetResourceType(ComplianceAssetSource source, String azureResourceGraphType,
                                ComplianceAssetCategory defaultCategory) {
        this.source = source;
        this.azureResourceGraphType = azureResourceGraphType;
        this.defaultCategory = defaultCategory;
    }

    /**
     * Returns the source that finds this type.
     *
     * @return the source
     */
    public ComplianceAssetSource getSource() {
        return source;
    }

    /**
     * Returns the lower-case Azure resource type that Resource Graph reports for this type.
     *
     * @return the Azure type, or null for a type not found through Resource Graph
     */
    public String getAzureResourceGraphType() {
        return azureResourceGraphType;
    }

    /**
     * Returns the category a new find of this type gets.
     *
     * @return the default category
     */
    public ComplianceAssetCategory getDefaultCategory() {
        return defaultCategory;
    }

    /**
     * Finds the type that matches an Azure resource type, ignoring case.
     *
     * @param azureType the Azure resource type as Resource Graph reports it
     * @return the matching type, or null when none matches
     */
    public static ComplianceAssetResourceType fromAzureResourceGraphType(String azureType) {
        if (azureType == null) {
            return null;
        }
        for (ComplianceAssetResourceType type : values()) {
            if (type.azureResourceGraphType != null && type.azureResourceGraphType.equalsIgnoreCase(azureType)) {
                return type;
            }
        }
        return null;
    }
}
