package com.korur.oba.connect.azure.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.mock_data.AzureConnectionMocks;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.repository.AzureConnectionSubscriptionRepository;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The checks of the Azure Backup vault, backup instance, backup policy and storage account ids.
 */
class AzureConnectionValidatorBackupUnitTest {

    private static final String DP = "Microsoft.DataProtection";
    private final UUID subscriptionId = UUID.randomUUID();
    private final AzureConnection connection = AzureConnectionMocks.connection();
    private final AzureConnectionValidator validator = new AzureConnectionValidator(
            mock(AzureConnectionRepository.class), mock(AzureConnectionSubscriptionRepository.class),
            mock(OidcAssertionService.class), mock(LoggingService.class));

    private AzureResourceId resource(String provider, String type, String name, String parent) {
        return new AzureResourceId(subscriptionId, "rg", provider, type, name, parent);
    }

    private void assertUnexpectedResponse(ApplicationException exception) {
        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
    }

    @Nested
    @DisplayName("ensureBackupVault")
    class EnsureBackupVault {

        @Test
        @DisplayName("A backup vault passes, its provider and type matched ignoring case")
        void backupVaultInAnyCase_passes() {
            // Arrange: a vault id spelled in lower case.
            AzureResourceId vault = resource("microsoft.dataprotection", "BACKUPVAULTS", "vault-1", null);

            // Act and assert: no error.
            assertThatCode(() -> validator.ensureBackupVault(connection, vault)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Another type of resource is refused as not a backup vault")
        void otherType_isRefusedAsNotABackupVault() {
            // Arrange: a storage account id.
            AzureResourceId account = resource("Microsoft.Storage", "storageAccounts", "stdata", null);

            // Act and assert: the not-a-vault validation error.
            assertThatThrownBy(() -> validator.ensureBackupVault(connection, account))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(
                            exception.getErrorCode())
                            .isEqualTo(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_NOT_BACKUP_VAULT.getCode()));
        }

        @Test
        @DisplayName("A missing, traversing or child id is refused as an invalid resource id")
        void unsafeId_isRefusedAsInvalid() {
            // Arrange: ids that must never reach a Resource Manager path.
            AzureResourceId[] invalid = {
                    null,
                    new AzureResourceId(null, "rg", DP, "backupVaults", "vault-1", null),
                    resource(DP, "backupVaults", "..", null),
                    resource(DP, "backupVaults", "v/../x", null),
                    resource(DP, "backupVaults", "vault-1", "parent"),
                    resource(DP, "backupVaults", null, null)
            };

            // Act and assert: every one is the invalid-id validation error.
            for (AzureResourceId candidate : invalid) {
                assertThatThrownBy(() -> validator.ensureBackupVault(connection, candidate))
                        .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(
                                exception.getErrorCode())
                                .isEqualTo(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID.getCode()));
            }
        }
    }

    @Nested
    @DisplayName("ensureBackupInstance")
    class EnsureBackupInstance {

        @Test
        @DisplayName("A backup instance inside a vault passes")
        void instanceInVault_passes() {
            // Arrange: an instance with its vault as parent.
            AzureResourceId instance = resource(DP, "backupVaults/backupInstances", "inst-1", "vault-1");

            // Act and assert: no error.
            assertThatCode(() -> validator.ensureBackupInstance(connection, instance)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Another type, a top-level id, a missing id or an unsafe part is an invalid resource id")
        void anythingElse_isInvalid() {
            // Arrange: ids that are not a backup instance in a vault.
            AzureResourceId[] invalid = {
                    null,
                    resource(DP, "backupVaults", "vault-1", null),
                    resource(DP, "backupVaults/backupInstances", "inst-1", null),
                    resource(DP, "backupVaults/backupPolicies", "policy-1", "vault-1"),
                    resource(DP, "backupVaults/backupInstances", "..", "vault-1"),
                    resource(DP, "backupVaults/backupInstances", "inst-1", "va/ult")
            };

            // Act and assert: every one is the invalid-id validation error.
            for (AzureResourceId candidate : invalid) {
                assertThatThrownBy(() -> validator.ensureBackupInstance(connection, candidate))
                        .isInstanceOfSatisfying(ValidationException.class, exception -> assertThat(
                                exception.getErrorCode())
                                .isEqualTo(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID.getCode()));
            }
        }
    }

    @Nested
    @DisplayName("ensureBackupPolicy")
    class EnsureBackupPolicy {

        @Test
        @DisplayName("A backup policy inside a vault passes")
        void policyInVault_passes() {
            // Arrange: a policy with its vault as parent.
            AzureResourceId policy = resource(DP, "backupVaults/backupPolicies", "blob-policy", "vault-1");

            // Act and assert: no error.
            assertThatCode(() -> validator.ensureBackupPolicy(connection, policy)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Anything else means Azure's answer is not what it seems")
        void anythingElse_isAnUnexpectedResponse() {
            // Arrange: ids that are not a backup policy in a vault.
            AzureResourceId[] invalid = {
                    null,
                    resource(DP, "backupVaults/backupInstances", "inst-1", "vault-1"),
                    resource(DP, "backupVaults/backupPolicies", "blob-policy", null),
                    resource(DP, "backupVaults/backupPolicies", "..", "vault-1")
            };

            // Act and assert: every one is the unexpected-response error.
            for (AzureResourceId candidate : invalid) {
                assertThatThrownBy(() -> validator.ensureBackupPolicy(connection, candidate))
                        .isInstanceOfSatisfying(ApplicationException.class,
                                AzureConnectionValidatorBackupUnitTest.this::assertUnexpectedResponse);
            }
        }
    }

    @Nested
    @DisplayName("ensureStorageAccount")
    class EnsureStorageAccount {

        @Test
        @DisplayName("A top-level storage account passes")
        void storageAccount_passes() {
            // Arrange: a storage account id.
            AzureResourceId account = resource("Microsoft.Storage", "storageAccounts", "stdata", null);

            // Act and assert: no error.
            assertThatCode(() -> validator.ensureStorageAccount(connection, account)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Anything else means Azure's answer is not what it seems")
        void anythingElse_isAnUnexpectedResponse() {
            // Arrange: ids that are not a top-level storage account.
            AzureResourceId[] invalid = {
                    null,
                    resource("Microsoft.Storage", "storageAccounts", "stdata", "parent"),
                    resource("Microsoft.Storage", "fileServices", "stdata", null),
                    resource("Microsoft.Compute", "storageAccounts", "stdata", null),
                    resource("Microsoft.Storage", "storageAccounts", "a?b", null)
            };

            // Act and assert: every one is the unexpected-response error.
            for (AzureResourceId candidate : invalid) {
                assertThatThrownBy(() -> validator.ensureStorageAccount(connection, candidate))
                        .isInstanceOfSatisfying(ApplicationException.class,
                                AzureConnectionValidatorBackupUnitTest.this::assertUnexpectedResponse);
            }
        }
    }
}
