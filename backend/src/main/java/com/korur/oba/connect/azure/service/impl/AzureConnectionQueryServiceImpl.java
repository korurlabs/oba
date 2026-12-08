package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import static com.korur.oba.connect.azure.constant.service.AzureConnectionQueryServiceLogConstant.*;

import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.response.AzureConnectionResponse;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.entity.AzureConnectionSubscription;
import com.korur.oba.connect.azure.enums.AzureConnectionStatus;
import com.korur.oba.connect.azure.helper.AzureResourceIdParser;
import com.korur.oba.connect.azure.mapper.AzureConnectionMapper;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.repository.AzureConnectionSubscriptionRepository;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.connect.azure.validator.AzureConnectionValidator;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Reads an organization's Azure connections. Every read for a user loads the connection by id and
 * organization through {@link AzureConnectionValidator#ensureConnectionExists}, so another
 * organization's connection answers 404. The yes/no reads for background jobs also take the
 * organization, so another organization's connection reads as not connected and not listed. The
 * check before a server is bound to a connection and the name lookup for other domains' lists take
 * the organization as well; only {@link #listCheckableConnectionIds} and
 * {@link #listOrganizationIdsWithConnectedConnection} span every organization, for the daily jobs.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AzureConnectionQueryServiceImpl implements AzureConnectionQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureConnectionQueryServiceImpl.class);

    private static final List<AzureConnectionStatus> CHECKABLE_STATUSES =
            List.of(AzureConnectionStatus.CONNECTED, AzureConnectionStatus.FAILING);

    private final AzureConnectionRepository connectionRepository;
    private final AzureConnectionSubscriptionRepository subscriptionRepository;
    private final AzureConnectionMapper connectionMapper;
    private final AzureConnectionValidator connectionValidator;
    private final OidcAssertionService oidcAssertionService;

    // Records the check of a vault id.
    private final LoggingService loggingService;

    @Override
    public List<AzureConnectionResponse> listConnections(UUID organizationId) {
        List<AzureConnection> connections = connectionRepository.findAllByOrganizationIdOrderByNameAsc(organizationId);
        List<AzureConnectionResponse> responses = new ArrayList<>();
        if (connections.isEmpty()) {
            return responses;
        }

        List<UUID> connectionIds = new ArrayList<>();
        for (AzureConnection connection : connections) {
            connectionIds.add(connection.getId());
        }
        Map<UUID, List<AzureConnectionSubscription>> subscriptionsByConnection =
                groupByConnection(subscriptionRepository.findByConnectionIdIn(connectionIds));

        String issuerUrl = issuerUrl();
        for (AzureConnection connection : connections) {
            List<AzureConnectionSubscription> subscriptions = subscriptionsByConnection.get(connection.getId());
            if (subscriptions == null) {
                subscriptions = new ArrayList<>();
            }
            responses.add(connectionMapper.toResponse(connection, subscriptions, issuerUrl));
        }
        return responses;
    }

    @Override
    public AzureConnectionResponse getConnection(UUID organizationId, UUID connectionId) {
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        return toResponse(connection);
    }

    @Override
    public AzureConnectionResponse getConnectedConnection(UUID organizationId, UUID connectionId) {
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        connectionValidator.ensureConnected(connection);
        return toResponse(connection);
    }

    @Override
    public AzureResourceId getReadablePostgresFlexibleServer(UUID organizationId, UUID connectionId,
                                                             String resourceId) {
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        connectionValidator.ensureConnected(connection);
        // A malformed id parses to null, which the validator refuses as VAL_AZURE_RESOURCE_ID_INVALID.
        AzureResourceId server = AzureResourceIdParser.parse(resourceId).orElse(null);
        connectionValidator.ensurePostgresFlexibleServer(connection, server);
        connectionValidator.ensureSubscriptionListed(connection, server.subscriptionId());
        return server;
    }

    /**
     * Checks, before a vault is followed, that the request may read it through the connection.
     *
     * Step 1 - The connection:
     * The organization must have the connection, and its last check must have succeeded.
     *
     * Step 2 - The vault id:
     * The id must name a backup vault in a subscription the connection lists, so no read ever
     * reaches a resource the admin did not give the identity.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param connectionId   the connection the vault is read through
     * @param resourceId     the vault's resource id as entered
     * @return the parts of the vault's resource id
     */
    @Override
    public AzureResourceId getReadableBackupVault(UUID organizationId, UUID connectionId, String resourceId) {
        // Record which connection a vault id is checked against; the id itself is logged once it is known to be safe.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, BACKUP_VAULT_CHECKING, organizationId, connectionId);
        // The connection must belong to the organization of the request.
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        // Only a connection Azure accepted at its last check is used.
        connectionValidator.ensureConnected(connection);
        // Split the id into its parts; a malformed id becomes null, which the next step refuses.
        AzureResourceId vault = AzureResourceIdParser.parse(resourceId).orElse(null);
        // The id must name a backup vault whose parts are safe in a path.
        connectionValidator.ensureBackupVault(connection, vault);
        // The vault's subscription must be one the identity could read at the last check.
        connectionValidator.ensureSubscriptionListed(connection, vault.subscriptionId());
        // Record the vault the id names.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, BACKUP_VAULT_CHECKED, organizationId, connectionId,
                vault.name());
        return vault;
    }

    @Override
    public Map<UUID, String> getConnectionNames(UUID organizationId, Collection<UUID> connectionIds) {
        if (connectionIds.isEmpty()) {
            return Map.of();
        }
        return connectionRepository.findAllByOrganizationIdAndIdIn(organizationId, connectionIds).stream()
                .collect(Collectors.toMap(AzureConnection::getId, AzureConnection::getName));
    }

    @Override
    public boolean isConnected(UUID organizationId, UUID connectionId) {
        Optional<AzureConnection> connection =
                connectionRepository.findByIdAndOrganizationId(connectionId, organizationId);
        return connection.isPresent() && connection.get().getStatus() == AzureConnectionStatus.CONNECTED;
    }

    @Override
    public boolean isSubscriptionListed(UUID organizationId, UUID connectionId, UUID subscriptionId) {
        if (connectionRepository.findByIdAndOrganizationId(connectionId, organizationId).isEmpty()) {
            return false;
        }
        return subscriptionRepository.existsByConnectionIdAndSubscriptionId(connectionId, subscriptionId);
    }

    @Override
    public List<UUID> listCheckableConnectionIds() {
        return connectionRepository.findIdsByStatusIn(CHECKABLE_STATUSES);
    }

    @Override
    public List<UUID> listConnectedConnectionIds(UUID organizationId) {
        return connectionRepository.findIdsByOrganizationIdAndStatus(organizationId, AzureConnectionStatus.CONNECTED);
    }

    @Override
    public List<UUID> listOrganizationIdsWithConnectedConnection() {
        return connectionRepository.findOrganizationIdsByStatus(AzureConnectionStatus.CONNECTED);
    }

    private AzureConnectionResponse toResponse(AzureConnection connection) {
        List<AzureConnectionSubscription> subscriptions = subscriptionRepository.findByConnectionId(connection.getId());
        return connectionMapper.toResponse(connection, subscriptions, issuerUrl());
    }

    /**
     * The issuer URL the admin enters in the federated credential, or null when the deployment has
     * no issuer: existing connections stay readable then, but cannot be checked.
     */
    private String issuerUrl() {
        if (!oidcAssertionService.isConfigured()) {
            return null;
        }
        return oidcAssertionService.getDiscovery().issuer();
    }

    /**
     * Groups subscriptions by their connection, keeping the order the repository returned.
     */
    private static Map<UUID, List<AzureConnectionSubscription>> groupByConnection(
            List<AzureConnectionSubscription> subscriptions) {
        Map<UUID, List<AzureConnectionSubscription>> grouped = new HashMap<>();
        for (AzureConnectionSubscription subscription : subscriptions) {
            UUID connectionId = subscription.getConnection().getId();
            List<AzureConnectionSubscription> group = grouped.get(connectionId);
            if (group == null) {
                group = new ArrayList<>();
                grouped.put(connectionId, group);
            }
            group.add(subscription);
        }
        return grouped;
    }
}
