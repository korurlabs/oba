package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureResourceManagerClient;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureResourceInventoryPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.mock_data.AzureConnectionMocks;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.validator.AzureConnectionValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AzureResourceManagerQueryServiceImplUnitTest {

    private final AzureConnectionRepository repository = mock(AzureConnectionRepository.class);
    private final AzureResourceManagerClient client = mock(AzureResourceManagerClient.class);
    private final AzureConnectionValidator validator = mock(AzureConnectionValidator.class);
    private final AzureResourceManagerQueryServiceImpl service =
            new AzureResourceManagerQueryServiceImpl(repository, client, validator, mock(LoggingService.class));

    private final UUID organizationId = UUID.randomUUID();
    private final AzureResourceId server = AzureConnectionMocks.postgresServer();

    @Test
    void listSubscriptions_knownConnection_readsAsThatConnection() {
        AzureConnection connection = AzureConnectionMocks.connection();
        List<AzureSubscriptionPayload> subscriptions =
                List.of(new AzureSubscriptionPayload(UUID.randomUUID(), "Production", "Enabled"));
        when(repository.findById(connection.getId())).thenReturn(Optional.of(connection));
        when(client.listSubscriptions(connection)).thenReturn(subscriptions);

        List<AzureSubscriptionPayload> result = service.listSubscriptions(connection.getId());

        assertThat(result).isEqualTo(subscriptions);
    }

    @Test
    void listSubscriptions_unknownConnection_isNotFoundWithoutAzureCall() {
        UUID connectionId = UUID.randomUUID();
        when(repository.findById(connectionId)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> service.listSubscriptions(connectionId));

        assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainAzureError.NOT_AZURE_CONNECTION_FOUND.getCode());
        verify(client, never()).listSubscriptions(any());
    }

    private AzureConnection knownConnection() {
        AzureConnection connection = AzureConnectionMocks.connection();
        when(validator.ensureConnectionExists(organizationId, connection.getId())).thenReturn(connection);
        return connection;
    }

    @Test
    void listResourceInventory_listsSubscriptionsLiveThenQueriesThemInResourceGraph() {
        AzureConnection connection = knownConnection();
        UUID subscriptionId = UUID.randomUUID();
        List<String> types = List.of("microsoft.keyvault/vaults");
        List<AzureSubscriptionPayload> subscriptions =
                List.of(new AzureSubscriptionPayload(subscriptionId, "Production", "Enabled"));
        List<AzureGraphResourcePayload> resources = List.of(new AzureGraphResourcePayload("/subscriptions/x/v",
                "kv", "microsoft.keyvault/vaults", "westeurope", "rg", subscriptionId, Map.of()));
        when(client.listSubscriptions(connection)).thenReturn(subscriptions);
        when(client.listResources(connection, List.of(subscriptionId), types)).thenReturn(resources);

        AzureResourceInventoryPayload result = service.listResourceInventory(organizationId, connection.getId(), types);

        assertThat(result.subscriptions()).isEqualTo(subscriptions);
        assertThat(result.resources()).isEqualTo(resources);
        InOrder order = inOrder(validator, client);
        order.verify(validator).ensureConnected(connection);
        order.verify(client).listSubscriptions(connection);
        order.verify(client).listResources(connection, List.of(subscriptionId), types);
    }

    @Test
    void listResourceInventory_noSubscription_makesNoResourceGraphCall() {
        AzureConnection connection = knownConnection();
        when(client.listSubscriptions(connection)).thenReturn(List.of());

        AzureResourceInventoryPayload result =
                service.listResourceInventory(organizationId, connection.getId(), List.of("microsoft.keyvault/vaults"));

        assertThat(result.subscriptions()).isEmpty();
        assertThat(result.resources()).isEmpty();
        verify(client, never()).listResources(any(), any(), any());
    }

    @Test
    void listResourceInventory_notConnected_isConflictWithoutAzureCall() {
        AzureConnection connection = knownConnection();
        doThrow(new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED))
                .when(validator).ensureConnected(connection);
        List<String> types = List.of("microsoft.keyvault/vaults");

        assertThrows(ConflictException.class,
                () -> service.listResourceInventory(organizationId, connection.getId(), types));

        verifyNoInteractions(client);
    }

    @Test
    void getPostgresFlexibleServerWithBackups_allChecksPass_checksOnceThenReadsServerAndBackups() {
        AzureConnection connection = knownConnection();
        AzurePostgresServerPayload payload = new AzurePostgresServerPayload(7, true, Instant.now());
        List<AzurePostgresBackupPayload> backups =
                List.of(new AzurePostgresBackupPayload("backup_1", "Full", Instant.now()));
        when(client.getPostgresFlexibleServer(connection, server)).thenReturn(Optional.of(payload));
        when(client.listPostgresFlexibleBackups(connection, server)).thenReturn(Optional.of(backups));

        AzurePostgresServerBackupsPayload result =
                service.getPostgresFlexibleServerWithBackups(organizationId, connection.getId(), server);

        assertThat(result.server()).isEqualTo(payload);
        assertThat(result.backups()).isEqualTo(backups);
        InOrder order = inOrder(validator, client);
        order.verify(validator).ensureConnectionExists(organizationId, connection.getId());
        order.verify(validator).ensureConnected(connection);
        order.verify(validator).ensurePostgresFlexibleServer(connection, server);
        order.verify(validator).ensureSubscriptionListed(connection, server.subscriptionId());
        order.verify(client).getPostgresFlexibleServer(connection, server);
        order.verify(client).listPostgresFlexibleBackups(connection, server);
        verify(validator, times(1)).ensureConnectionExists(any(), any());
    }

    @Test
    void getPostgresFlexibleServerWithBackups_serverAbsentInAzure_isNotFoundWithoutBackupRead() {
        AzureConnection connection = knownConnection();
        when(client.getPostgresFlexibleServer(connection, server)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> service.getPostgresFlexibleServerWithBackups(organizationId, connection.getId(), server));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_POSTGRES_SERVER_FOUND.getCode());
        verify(client, never()).listPostgresFlexibleBackups(any(), any());
    }

    @Test
    void getPostgresFlexibleServerWithBackups_serverGoneBeforeTheBackupRead_isNotFound() {
        AzureConnection connection = knownConnection();
        when(client.getPostgresFlexibleServer(connection, server))
                .thenReturn(Optional.of(new AzurePostgresServerPayload(7, false, null)));
        when(client.listPostgresFlexibleBackups(connection, server)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> service.getPostgresFlexibleServerWithBackups(organizationId, connection.getId(), server));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_POSTGRES_SERVER_FOUND.getCode());
    }

    @Test
    void getPostgresFlexibleServerWithBackups_connectionOfAnotherOrganization_isNotFoundWithoutAzureCall() {
        UUID connectionId = UUID.randomUUID();
        when(validator.ensureConnectionExists(organizationId, connectionId))
                .thenThrow(new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_CONNECTION_FOUND));

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> service.getPostgresFlexibleServerWithBackups(organizationId, connectionId, server));

        assertThat(exception.getErrorCode()).isEqualTo(ExceptionDomainAzureError.NOT_AZURE_CONNECTION_FOUND.getCode());
        verifyNoInteractions(client);
    }

    @Test
    void getPostgresFlexibleServerWithBackups_notConnected_isConflictWithoutAzureCall() {
        AzureConnection connection = knownConnection();
        doThrow(new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED))
                .when(validator).ensureConnected(connection);

        assertThrows(ConflictException.class,
                () -> service.getPostgresFlexibleServerWithBackups(organizationId, connection.getId(), server));

        verifyNoInteractions(client);
    }

    @Test
    void getPostgresFlexibleServerWithBackups_subscriptionNotListed_isConflictWithoutAzureCall() {
        AzureConnection connection = knownConnection();
        doThrow(new ConflictException(ExceptionDomainAzureError.STA_AZURE_SUBSCRIPTION_NOT_LISTED))
                .when(validator).ensureSubscriptionListed(connection, server.subscriptionId());

        ConflictException exception = assertThrows(ConflictException.class,
                () -> service.getPostgresFlexibleServerWithBackups(organizationId, connection.getId(), server));

        assertThat(exception.getErrorCode())
                .isEqualTo(ExceptionDomainAzureError.STA_AZURE_SUBSCRIPTION_NOT_LISTED.getCode());
        verifyNoInteractions(client);
    }

    @Test
    void getPostgresFlexibleServerWithBackups_otherResourceType_isValidationWithoutAzureCall() {
        AzureConnection connection = knownConnection();
        doThrow(new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_NOT_POSTGRES_FLEXIBLE_SERVER))
                .when(validator).ensurePostgresFlexibleServer(connection, server);

        assertThrows(ValidationException.class,
                () -> service.getPostgresFlexibleServerWithBackups(organizationId, connection.getId(), server));

        verifyNoInteractions(client);
    }
}
