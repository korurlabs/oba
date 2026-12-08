package com.korur.oba.connect.azure.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureResourceInventoryPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;

/**
 * The only entry point through which the application reads Azure Resource Manager. Every method
 * reads as the identity of the connection it names, so a caller never handles a credential or a
 * token. The reads of an organization's resources take the organization too: they load the
 * connection by id and organization, require it to be CONNECTED and read only resources in a
 * subscription the connection lists.
 */
public interface AzureResourceManagerQueryService {

    /**
     * Lists the subscriptions the identity of the connection can read, as a check of the
     * connection does.
     *
     * @param connectionId the connection; it must have a client id
     * @return the subscriptions, empty when the identity can read none
     */
    List<AzureSubscriptionPayload> listSubscriptions(UUID connectionId);

    /**
     * Reads the backup settings of a PostgreSQL flexible server and lists its backups, automatic
     * and on-demand, through the organization's connection. The connection is loaded and checked
     * once for both reads.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection, which must belong to the organization and be
     *                       CONNECTED
     * @param server         the server; it must be a Microsoft.DBforPostgreSQL/flexibleServers
     *                       resource in a subscription the connection lists
     * @return the server's backup settings and its backups in Azure's order
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AZURE_CONNECTION_FOUND
     *         for a connection the organization does not have, NOT_AZURE_POSTGRES_SERVER_FOUND when
     *         Azure has no such server
     */
    AzurePostgresServerBackupsPayload getPostgresFlexibleServerWithBackups(UUID organizationId, UUID connectionId,
                                                                           AzureResourceId server);

    /**
     * Lists what the organization's connection can see: its subscriptions, read live as a check
     * does, and the resources of the given types in them through one Resource Graph query. Both
     * reads need only the Reader role the connection already has. It is complete or it throws.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection, which must belong to the organization and be
     *                       CONNECTED
     * @param resourceTypes  the lower-case Azure resource types to list, not empty
     * @return the subscriptions and the resources; no resources when the identity reads no
     *         subscription
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AZURE_CONNECTION_FOUND
     *         for a connection the organization does not have
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AZURE_CONNECTION_NOT_CONNECTED
     *         for a connection that is not CONNECTED
     */
    AzureResourceInventoryPayload listResourceInventory(UUID organizationId, UUID connectionId,
                                                        List<String> resourceTypes);
}
