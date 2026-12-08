package com.korur.oba.connect.azure.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.response.AzureConnectionResponse;

/**
 * Reads of an organization's Azure connections, for the admins' pages and for the apps that read
 * Azure through a connection.
 */
public interface AzureConnectionQueryService {

    /**
     * Lists the organization's connections in name order, each with its subscriptions.
     *
     * @param organizationId organization of the request
     * @return the connections
     */
    List<AzureConnectionResponse> listConnections(UUID organizationId);

    /**
     * Returns one connection of the organization.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the connection
     */
    AzureConnectionResponse getConnection(UUID organizationId, UUID connectionId);

    /**
     * Returns one connection of the organization that is CONNECTED, for a caller about to bind
     * something to it.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the connection
     */
    AzureConnectionResponse getConnectedConnection(UUID organizationId, UUID connectionId);

    /**
     * Ensures a PostgreSQL flexible server can be read through the organization's connection, for a
     * caller about to bind the server to it: the organization has the connection, it is CONNECTED,
     * the resource id names a top-level PostgreSQL flexible server and its subscription is listed
     * for the connection. Azure is not called.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @param resourceId     the resource id as entered, trimmed
     * @return the parts of the resource id
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AZURE_CONNECTION_FOUND
     *         for a connection the organization does not have
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AZURE_CONNECTION_NOT_CONNECTED
     *         for a connection that is not CONNECTED, STA_AZURE_SUBSCRIPTION_NOT_LISTED for a subscription
     *         the connection does not list
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException VAL_AZURE_RESOURCE_ID_INVALID
     *         for a malformed resource id, VAL_AZURE_RESOURCE_NOT_POSTGRES_FLEXIBLE_SERVER for another
     *         type of resource
     */
    AzureResourceId getReadablePostgresFlexibleServer(UUID organizationId, UUID connectionId, String resourceId);

    /**
     * Ensures an Azure Backup vault can be read through the organization's connection, for a caller
     * about to follow the vault: the organization has the connection, it is CONNECTED, the resource
     * id names a top-level Microsoft.DataProtection/backupVaults resource and its subscription is
     * listed for the connection. Azure is not called.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @param resourceId     the resource id as entered
     * @return the parts of the resource id
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AZURE_CONNECTION_FOUND
     *         for a connection the organization does not have
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AZURE_CONNECTION_NOT_CONNECTED
     *         for a connection that is not CONNECTED, STA_AZURE_SUBSCRIPTION_NOT_LISTED for a subscription
     *         the connection does not list
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException VAL_AZURE_RESOURCE_ID_INVALID
     *         for a malformed resource id, VAL_AZURE_RESOURCE_NOT_BACKUP_VAULT for another type of resource
     */
    AzureResourceId getReadableBackupVault(UUID organizationId, UUID connectionId, String resourceId);

    /**
     * Resolves the names of connections of the organization, for lists of another domain that show
     * which connection a row reads through.
     *
     * @param organizationId the organization of the connections
     * @param connectionIds  the connections; may be empty
     * @return the name per connection id; an id of another organization or an unknown id has no entry
     */
    Map<UUID, String> getConnectionNames(UUID organizationId, Collection<UUID> connectionIds);

    /**
     * Tells whether the organization has the connection and it is CONNECTED, for a background job
     * that holds the ids from a row of that organization. A connection of another organization
     * reads as not connected.
     *
     * @param organizationId organization the connection must belong to
     * @param connectionId   ID of the connection
     * @return true when the organization has the connection and it is CONNECTED
     */
    boolean isConnected(UUID organizationId, UUID connectionId);

    /**
     * Tells whether the identity of the organization's connection could read the subscription at
     * the last successful check. A connection of another organization lists no subscription.
     *
     * @param organizationId organization the connection must belong to
     * @param connectionId   ID of the connection
     * @param subscriptionId the Azure subscription id
     * @return true when the organization has the connection and the subscription is listed for it
     */
    boolean isSubscriptionListed(UUID organizationId, UUID connectionId, UUID subscriptionId);

    /**
     * Lists the IDs of the connections the daily check re-verifies: every CONNECTED and FAILING
     * one. A PENDING connection has never been verified and waits for an admin.
     *
     * @return the IDs, in ID order
     */
    List<UUID> listCheckableConnectionIds();

    /**
     * Lists the IDs of the organization's CONNECTED connections, for a background job that reads
     * through each of them.
     *
     * @param organizationId the organization
     * @return the IDs, in ID order; empty when the organization has none
     */
    List<UUID> listConnectedConnectionIds(UUID organizationId);

    /**
     * Lists the organizations with at least one CONNECTED connection, for a daily job that walks
     * them.
     *
     * @return the organization IDs, each once, in ID order
     */
    List<UUID> listOrganizationIdsWithConnectedConnection();
}
