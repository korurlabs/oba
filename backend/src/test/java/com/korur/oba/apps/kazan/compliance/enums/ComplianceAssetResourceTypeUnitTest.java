package com.korur.oba.apps.kazan.compliance.enums;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal

class ComplianceAssetResourceTypeUnitTest {

    @Test
    void values_areExactlyTheEightDiscoveredTypes() {
        assertThat(ComplianceAssetResourceType.values()).containsExactly(
                ComplianceAssetResourceType.AZURE_SUBSCRIPTION,
                ComplianceAssetResourceType.AZURE_AKS_CLUSTER,
                ComplianceAssetResourceType.AZURE_CONTAINER_REGISTRY,
                ComplianceAssetResourceType.AZURE_KEY_VAULT,
                ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER,
                ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT,
                ComplianceAssetResourceType.GITHUB_ORGANIZATION,
                ComplianceAssetResourceType.GITHUB_REPOSITORY);
    }

    @Test
    void getSource_splitsAzureAndGithub() {
        for (ComplianceAssetResourceType type : ComplianceAssetResourceType.values()) {
            if (type.name().startsWith("AZURE_")) {
                assertThat(type.getSource()).isEqualTo(ComplianceAssetSource.AZURE);
            } else {
                assertThat(type.getSource()).isEqualTo(ComplianceAssetSource.GITHUB);
            }
        }
    }

    @Test
    void fromAzureResourceGraphType_ignoresCase() {
        assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType("Microsoft.KeyVault/vaults"))
                .isEqualTo(ComplianceAssetResourceType.AZURE_KEY_VAULT);
        assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType("microsoft.dbforpostgresql/flexibleservers"))
                .isEqualTo(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER);
    }

    @Test
    void fromAzureResourceGraphType_unknownOrNull_isNull() {
        assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType("microsoft.compute/virtualmachines")).isNull();
        assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType(null)).isNull();
    }

    @Test
    void getDefaultCategory_isServiceForAccountsInfrastructureForAzureResourcesSoftwareForRepositories() {
        assertThat(ComplianceAssetResourceType.AZURE_SUBSCRIPTION.getDefaultCategory())
                .isEqualTo(ComplianceAssetCategory.THIRD_PARTY_SERVICE);
        assertThat(ComplianceAssetResourceType.GITHUB_ORGANIZATION.getDefaultCategory())
                .isEqualTo(ComplianceAssetCategory.THIRD_PARTY_SERVICE);
        assertThat(ComplianceAssetResourceType.AZURE_AKS_CLUSTER.getDefaultCategory())
                .isEqualTo(ComplianceAssetCategory.INFRASTRUCTURE);
        assertThat(ComplianceAssetResourceType.AZURE_KEY_VAULT.getDefaultCategory())
                .isEqualTo(ComplianceAssetCategory.INFRASTRUCTURE);
        assertThat(ComplianceAssetResourceType.GITHUB_REPOSITORY.getDefaultCategory())
                .isEqualTo(ComplianceAssetCategory.SOFTWARE);
    }
}
