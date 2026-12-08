package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.mapper.AzureConnectionMapperImpl;
import com.korur.oba.connect.azure.mock_data.AzureConnectionMocks;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.repository.AzureConnectionSubscriptionRepository;
import com.korur.oba.connect.azure.validator.AzureConnectionValidator;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

class AzureConnectionQueryServiceImplBackupVaultUnitTest {

    private static final String VAULT_ID = "/subscriptions/" + AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID
            + "/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/vault-1";

    private final AzureConnectionValidator validator = mock(AzureConnectionValidator.class);
    private final AzureConnectionQueryServiceImpl service = new AzureConnectionQueryServiceImpl(
            mock(AzureConnectionRepository.class), mock(AzureConnectionSubscriptionRepository.class),
            new AzureConnectionMapperImpl(), validator, mock(OidcAssertionService.class),
            mock(LoggingService.class));
    private final UUID organizationId = UUID.randomUUID();

    @Nested
    @DisplayName("getReadableBackupVault")
    class GetReadableBackupVault {

        @Test
        @DisplayName("The connection, its state, the vault type and the subscription are checked in order")
        void allChecksPass_checksInOrderAndReturnsTheParts() {
            // Arrange: a connection of the organization.
            AzureConnection connection = AzureConnectionMocks.connection();
            when(validator.ensureConnectionExists(organizationId, connection.getId())).thenReturn(connection);
            AzureResourceId expected = new AzureResourceId(AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID,
                    "rg-backup", "Microsoft.DataProtection", "backupVaults", "vault-1", null);

            // Act: check the vault id.
            AzureResourceId result = service.getReadableBackupVault(organizationId, connection.getId(), VAULT_ID);

            // Assert: the parts are returned and every check ran in order.
            assertThat(result).isEqualTo(expected);
            InOrder order = inOrder(validator);
            order.verify(validator).ensureConnectionExists(organizationId, connection.getId());
            order.verify(validator).ensureConnected(connection);
            order.verify(validator).ensureBackupVault(connection, expected);
            order.verify(validator).ensureSubscriptionListed(connection, expected.subscriptionId());
        }

        @Test
        @DisplayName("A malformed id is refused by the vault check before the subscription check")
        void malformedId_isRefusedBeforeTheSubscriptionCheck() {
            // Arrange: the vault check refuses the null an unparseable id becomes.
            AzureConnection connection = AzureConnectionMocks.connection();
            when(validator.ensureConnectionExists(organizationId, connection.getId())).thenReturn(connection);
            doThrow(new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID))
                    .when(validator).ensureBackupVault(eq(connection), isNull());

            // Act and assert: the validation error, and no subscription check.
            assertThatThrownBy(() -> service.getReadableBackupVault(organizationId, connection.getId(), "nonsense"))
                    .isInstanceOf(ValidationException.class);
            verify(validator, never()).ensureSubscriptionListed(any(), any());
        }

        @Test
        @DisplayName("A connection that is not connected is refused before the vault is looked at")
        void notConnected_checksNothingElse() {
            // Arrange: the connection check fails.
            AzureConnection connection = AzureConnectionMocks.connection();
            when(validator.ensureConnectionExists(organizationId, connection.getId())).thenReturn(connection);
            doThrow(new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED))
                    .when(validator).ensureConnected(connection);

            // Act and assert: the conflict, and no vault or subscription check.
            assertThatThrownBy(() -> service.getReadableBackupVault(organizationId, connection.getId(), VAULT_ID))
                    .isInstanceOf(ConflictException.class);
            verify(validator, never()).ensureBackupVault(any(), any());
            verify(validator, never()).ensureSubscriptionListed(any(), any());
        }

        @Test
        @DisplayName("A vault whose subscription the connection does not list is refused")
        void subscriptionNotListed_isRefused() {
            // Arrange: the subscription check fails.
            AzureConnection connection = AzureConnectionMocks.connection();
            when(validator.ensureConnectionExists(organizationId, connection.getId())).thenReturn(connection);
            doThrow(new ConflictException(ExceptionDomainAzureError.STA_AZURE_SUBSCRIPTION_NOT_LISTED))
                    .when(validator).ensureSubscriptionListed(any(), any());

            // Act and assert: the conflict.
            assertThatThrownBy(() -> service.getReadableBackupVault(organizationId, connection.getId(), VAULT_ID))
                    .isInstanceOf(ConflictException.class);
        }
    }
}
