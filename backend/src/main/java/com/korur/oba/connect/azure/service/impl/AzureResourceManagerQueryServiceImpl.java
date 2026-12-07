package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureResourceManagerClient;
import com.korur.oba.connect.azure.constant.AzureConnectionConstant;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureResourceInventoryPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.connect.azure.validator.AzureConnectionValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.azure.constant.service.AzureResourceManagerQueryServiceLogConstant.*;

/**
 * Reads Azure Resource Manager through one connection: it loads the connection and hands it to
 * {@link AzureResourceManagerClient}, which asks the connection's credential for a token. Before a
 * read of an organization's resource, {@link AzureConnectionValidator} checks the connection's
 * organization and state, the type of the resource and that the connection lists its
 * subscription, so no request leaves for Azure that the connection should not make.
 *
 * It runs outside any transaction on purpose. The connection is read in the repository's own short
 * transaction and the Azure call follows with no database connection or row lock held, so a slow
 * Azure answer never holds up a write of the same connection.
 */
@Service
@RequiredArgsConstructor
public class AzureResourceManagerQueryServiceImpl implements AzureResourceManagerQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureResourceManagerQueryServiceImpl.class);

    private final AzureConnectionRepository azureConnectionRepository;
    private final AzureResourceManagerClient azureResourceManagerClient;
    private final AzureConnectionValidator connectionValidator;
    private final LoggingService loggingService;

    @Override
    public List<AzureSubscriptionPayload> listSubscriptions(UUID connectionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_SUBSCRIPTIONS, connectionId);
        AzureConnection connection = loadConnection(connectionId);
        return azureResourceManagerClient.listSubscriptions(connection);
    }

    @Override
    public AzurePostgresServerBackupsPayload getPostgresFlexibleServerWithBackups(UUID organizationId,
                                                                                  UUID connectionId,
                                                                                  AzureResourceId server) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, READING_POSTGRES_SERVER_WITH_BACKUPS, connectionId,
                organizationId);
        AzureConnection connection = loadReadableConnection(organizationId, connectionId, server);
        AzurePostgresServerPayload serverPayload = azureResourceManagerClient
                .getPostgresFlexibleServer(connection, server)
                .orElseThrow(() -> postgresServerNotFound(connectionId));
        List<AzurePostgresBackupPayload> backups = azureResourceManagerClient
                .listPostgresFlexibleBackups(connection, server)
                .orElseThrow(() -> postgresServerNotFound(connectionId));
        return new AzurePostgresServerBackupsPayload(serverPayload, backups);
    }

    @Override
    public AzureResourceInventoryPayload listResourceInventory(UUID organizationId, UUID connectionId,
                                                               List<String> resourceTypes) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_RESOURCE_INVENTORY, connectionId, organizationId);
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        connectionValidator.ensureConnected(connection);
        List<AzureSubscriptionPayload> subscriptions = azureResourceManagerClient.listSubscriptions(connection);
        // A connection that sees no subscription has no resources either, so Resource Graph is not asked.
        if (subscriptions.isEmpty()) {
            return new AzureResourceInventoryPayload(List.of(), List.of());
        }
        List<UUID> subscriptionIds = new ArrayList<>();
        // Resource Graph is asked for exactly the subscriptions the connection sees.
        for (AzureSubscriptionPayload subscription : subscriptions) {
            subscriptionIds.add(subscription.subscriptionId());
        }
        List<AzureGraphResourcePayload> resources =
                azureResourceManagerClient.listResources(connection, subscriptionIds, resourceTypes);
        return new AzureResourceInventoryPayload(subscriptions, resources);
    }

    /**
     * Loads the organization's connection and runs every check a read of a PostgreSQL flexible
     * server needs, before any token is asked for.
     */
    private AzureConnection loadReadableConnection(UUID organizationId, UUID connectionId, AzureResourceId server) {
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        connectionValidator.ensureConnected(connection);
        connectionValidator.ensurePostgresFlexibleServer(connection, server);
        connectionValidator.ensureSubscriptionListed(connection, server.subscriptionId());
        return connection;
    }

    private NotFoundException postgresServerNotFound(UUID connectionId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, POSTGRES_SERVER_NOT_FOUND, connectionId);
        return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_POSTGRES_SERVER_FOUND,
                Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
    }

    private AzureConnection loadConnection(UUID connectionId) {
        return azureConnectionRepository.findById(connectionId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, CONNECTION_NOT_FOUND, connectionId);
            return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_CONNECTION_FOUND,
                    Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
        });
    }
}
