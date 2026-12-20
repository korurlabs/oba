package com.korur.oba.apps.kazan.compliance.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Pins the resource types discovery knows: exactly eight, each from one provider, each read from Azure Resource Graph
 * whatever the case, and each with the category a reviewer starts from.
 *
 * Bigger picture:
 * The values mirror a PostgreSQL enum and the Resource Graph query, so a value added or dropped here must be a
 * deliberate change of what discovery finds.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Discovered resource types")
class ComplianceAssetResourceTypeUnitTest {

    @Nested
    @DisplayName("The list of discovered types")
    class Values {

        @Test
        @DisplayName("Discovery knows exactly the six Azure, two GitHub and one Ulak resource types, in this order")
        void nineDiscoveredTypes_areListedInOrder() {
            // Act and Assert: the declared values are exactly the nine discovered types.
            assertThat(ComplianceAssetResourceType.values()).containsExactly(
                    ComplianceAssetResourceType.AZURE_SUBSCRIPTION,
                    ComplianceAssetResourceType.AZURE_AKS_CLUSTER,
                    ComplianceAssetResourceType.AZURE_CONTAINER_REGISTRY,
                    ComplianceAssetResourceType.AZURE_KEY_VAULT,
                    ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER,
                    ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT,
                    ComplianceAssetResourceType.GITHUB_ORGANIZATION,
                    ComplianceAssetResourceType.GITHUB_REPOSITORY,
                    ComplianceAssetResourceType.ULAK_DEVICE);
        }
    }

    @Nested
    @DisplayName("Which provider a type comes from")
    class GetSource {

        @ParameterizedTest
        @EnumSource(value = ComplianceAssetResourceType.class, names = "AZURE_.*",
                mode = EnumSource.Mode.MATCH_ALL)
        @DisplayName("Every Azure type is found by the Azure discovery")
        void azureType_comesFromAzure(ComplianceAssetResourceType azureType) {
            // Act and Assert: the Azure type names Azure as its source.
            assertThat(azureType.getSource()).isEqualTo(ComplianceAssetSource.AZURE);
        }

        @ParameterizedTest
        @EnumSource(value = ComplianceAssetResourceType.class, names = "GITHUB_.*",
                mode = EnumSource.Mode.MATCH_ALL)
        @DisplayName("Every GitHub type is found by the GitHub discovery")
        void githubType_comesFromGithub(ComplianceAssetResourceType githubType) {
            // Act and Assert: the GitHub type names GitHub as its source.
            assertThat(githubType.getSource()).isEqualTo(ComplianceAssetSource.GITHUB);
        }

        @Test
        @DisplayName("A Mac is found by the Ulak discovery")
        void ulakDevice_comesFromUlak() {
            // Act and Assert: the Mac type names Ulak as its source.
            assertThat(ComplianceAssetResourceType.ULAK_DEVICE.getSource()).isEqualTo(ComplianceAssetSource.ULAK);
        }
    }

    @Nested
    @DisplayName("Reading a type from Azure Resource Graph")
    class FromAzureResourceGraphType {

        @Test
        @DisplayName("A Resource Graph type is recognised whatever its case")
        void mixedOrLowerCase_isRecognised() {
            // Act and Assert: the mixed-case key vault and the lower-case PostgreSQL server are both recognised.
            assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType("Microsoft.KeyVault/vaults"))
                    .isEqualTo(ComplianceAssetResourceType.AZURE_KEY_VAULT);
            assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType("microsoft.dbforpostgresql/flexibleservers"))
                    .isEqualTo(ComplianceAssetResourceType.AZURE_POSTGRESQL_SERVER);
        }

        @Test
        @DisplayName("A type discovery does not track, or no type at all, is not recognised")
        void unknownOrMissingType_isNotRecognised() {
            // Act and Assert: a virtual machine and a missing type give no resource type.
            assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType("microsoft.compute/virtualmachines")).isNull();
            assertThat(ComplianceAssetResourceType.fromAzureResourceGraphType(null)).isNull();
        }
    }

    @Nested
    @DisplayName("The category a reviewer starts from")
    class GetDefaultCategory {

        @Test
        @DisplayName("Accounts are third-party services, Azure resources infrastructure, repositories software")
        void eachKindOfResource_startsInItsCategory() {
            // Act and Assert: subscriptions and organizations are services, resources infrastructure, repositories software.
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
            // Assert: a Mac starts as hardware.
            assertThat(ComplianceAssetResourceType.ULAK_DEVICE.getDefaultCategory())
                    .isEqualTo(ComplianceAssetCategory.HARDWARE);
        }
    }
}
