package com.korur.oba.connect.azure.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureConnectionConstant;
import com.korur.oba.connect.azure.constant.AzureConnectionExceptionLogConstant;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.enums.AzureConnectionStatus;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.helper.AzureResourceIdParser;
import com.korur.oba.connect.azure.helper.AzureResourceManagerErrorTranslator;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.repository.AzureConnectionSubscriptionRepository;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for the rules of an organization's Azure connections that a request annotation cannot
 * express: an issuer to sign with, the connection's organization, one name and one identity per
 * organization, a client id before a check, a connected state before a connection is used, and a
 * listed subscription and the right type of resource before a Resource Manager read.
 *
 * Each refusal logs a warn line and throws, so services call these methods first and never inline
 * a check.
 */
@Component
@RequiredArgsConstructor
public class AzureConnectionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureConnectionValidator.class);

    private final AzureConnectionRepository connectionRepository;
    private final AzureConnectionSubscriptionRepository subscriptionRepository;
    private final OidcAssertionService oidcAssertionService;
    private final LoggingService loggingService;

    /**
     * Ensures the deployment has an issuer that can sign, because without one Entra ID can never
     * accept a connection's assertion.
     *
     * @param organizationId organization of the request, for the log line
     * @throws NotFoundException NOT_AZURE_CONNECTIONS_UNAVAILABLE when no issuer is configured
     */
    public void ensureIssuerConfigured(UUID organizationId) {
        if (!oidcAssertionService.isConfigured()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.CONNECTIONS_UNAVAILABLE, organizationId);
            throw new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_CONNECTIONS_UNAVAILABLE);
        }
    }

    /**
     * Ensures the organization has the connection and returns it. A connection of another
     * organization is a missing one, so its existence does not leak.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @return the connection
     * @throws NotFoundException NOT_AZURE_CONNECTION_FOUND if the organization has no such connection
     */
    public AzureConnection ensureConnectionExists(UUID organizationId, UUID connectionId) {
        return connectionRepository.findByIdAndOrganizationId(connectionId, organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            AzureConnectionExceptionLogConstant.CONNECTION_NOT_FOUND, connectionId, organizationId);
                    return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_CONNECTION_FOUND,
                            Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
                });
    }

    /**
     * Ensures no connection of the organization has the name yet. The unique constraint on
     * (organization_id, name) backs this check against a concurrent write.
     *
     * @param organizationId organization of the request
     * @param name           name of the new connection
     * @throws ConflictException STA_AZURE_CONNECTION_NAME_DUPLICATE if the name is taken
     */
    public void ensureNameIsUnique(UUID organizationId, String name) {
        if (connectionRepository.existsByOrganizationIdAndName(organizationId, name)) {
            throw nameTaken(organizationId, name);
        }
    }

    /**
     * Ensures no other connection of the organization has the name, for an edit.
     *
     * @param organizationId organization of the request
     * @param name           new name of the connection
     * @param connectionId   ID of the connection being edited, which may keep its name
     * @throws ConflictException STA_AZURE_CONNECTION_NAME_DUPLICATE if another connection has the name
     */
    public void ensureNameIsUnique(UUID organizationId, String name, UUID connectionId) {
        if (connectionRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, name, connectionId)) {
            throw nameTaken(organizationId, name);
        }
    }

    /**
     * Ensures the organization does not connect the identity yet. Passes when the client id is
     * null, because connections without one name no identity and never collide, as in the unique
     * constraint.
     *
     * @param organizationId organization of the request
     * @param tenantId       tenant id of the new connection
     * @param clientId       client id of the new connection, may be null
     * @throws ConflictException STA_AZURE_CONNECTION_IDENTITY_DUPLICATE if a connection names the identity
     */
    public void ensureIdentityIsNew(UUID organizationId, UUID tenantId, UUID clientId) {
        if (clientId == null) {
            return;
        }
        if (connectionRepository.existsByOrganizationIdAndTenantIdAndClientId(organizationId, tenantId, clientId)) {
            throw identityTaken(organizationId, tenantId, clientId);
        }
    }

    /**
     * Ensures no other connection of the organization connects the identity, for an edit. Passes
     * when the client id is null.
     *
     * @param organizationId organization of the request
     * @param tenantId       new tenant id of the connection
     * @param clientId       new client id of the connection, may be null
     * @param connectionId   ID of the connection being edited, which may keep its identity
     * @throws ConflictException STA_AZURE_CONNECTION_IDENTITY_DUPLICATE if another connection names the identity
     */
    public void ensureIdentityIsNew(UUID organizationId, UUID tenantId, UUID clientId, UUID connectionId) {
        if (clientId == null) {
            return;
        }
        if (connectionRepository.existsByOrganizationIdAndTenantIdAndClientIdAndIdNot(organizationId, tenantId,
                clientId, connectionId)) {
            throw identityTaken(organizationId, tenantId, clientId);
        }
    }

    /**
     * Ensures the connection names its identity's client id, without which no token can be
     * requested.
     *
     * @param connection the connection to check
     * @throws ValidationException VAL_AZURE_CONNECTION_CLIENT_ID_MISSING if no client id is set
     */
    public void ensureClientIdSet(AzureConnection connection) {
        if (connection.getClientId() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.CONNECTION_CLIENT_ID_MISSING, connection.getId());
            throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_CONNECTION_CLIENT_ID_MISSING,
                    Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connection.getId()));
        }
    }

    /**
     * Ensures the last check of the connection succeeded, so it is only used while Azure accepts it.
     *
     * @param connection the connection to check
     * @throws ConflictException STA_AZURE_CONNECTION_NOT_CONNECTED if the status is not
     *                           {@link AzureConnectionStatus#CONNECTED}
     */
    public void ensureConnected(AzureConnection connection) {
        if (connection.getStatus() != AzureConnectionStatus.CONNECTED) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.CONNECTION_NOT_CONNECTED, connection.getId(),
                    connection.getStatus());
            throw new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED,
                    Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connection.getId(),
                            AzureConnectionConstant.FIELD_STATUS, connection.getStatus()));
        }
    }

    /**
     * Ensures the identity of the connection could read the subscription at its last successful
     * check, so a read never reaches a subscription the admin did not give the identity.
     *
     * @param connection     the connection, loaded for the organization of the request
     * @param subscriptionId the Azure subscription id of the resource to read
     * @throws ConflictException STA_AZURE_SUBSCRIPTION_NOT_LISTED if the subscription is not listed
     */
    public void ensureSubscriptionListed(AzureConnection connection, UUID subscriptionId) {
        if (!subscriptionRepository.existsByConnectionIdAndSubscriptionId(connection.getId(), subscriptionId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.SUBSCRIPTION_NOT_LISTED, connection.getId(), subscriptionId);
            throw new ConflictException(ExceptionDomainAzureError.STA_AZURE_SUBSCRIPTION_NOT_LISTED,
                    Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connection.getId(),
                            AzureConnectionConstant.FIELD_SUBSCRIPTION_ID, subscriptionId));
        }
    }

    /**
     * Ensures the resource is a top-level PostgreSQL flexible server whose parts may go into a
     * Resource Manager path. The provider and type match ignoring case, as Azure
     * treats resource ids. The segments are checked again here, because a caller may build the
     * resource id without {@link AzureResourceIdParser}.
     *
     * @param connection the connection the read goes through, for the log line
     * @param resource   the parts of the resource id
     * @throws ValidationException VAL_AZURE_RESOURCE_ID_INVALID if a part is missing or not allowed,
     *                             VAL_AZURE_RESOURCE_NOT_POSTGRES_FLEXIBLE_SERVER if it names another
     *                             type of resource
     */
    public void ensurePostgresFlexibleServer(AzureConnection connection, AzureResourceId resource) {
        if (resource == null || resource.subscriptionId() == null || resource.parentName() != null
                || !AzureResourceIdParser.isValidSegment(resource.resourceGroup())
                || !AzureResourceIdParser.isValidSegment(resource.provider())
                || !AzureResourceIdParser.isValidSegment(resource.resourceType())
                || !AzureResourceIdParser.isValidSegment(resource.name())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_ID_INVALID, connection.getId());
            throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID);
        }
        if (!AzureResourceManagerConstant.POSTGRES_PROVIDER.equalsIgnoreCase(resource.provider())
                || !AzureResourceManagerConstant.POSTGRES_FLEXIBLE_SERVERS_TYPE.equalsIgnoreCase(resource.resourceType())) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_NOT_POSTGRES_FLEXIBLE_SERVER, connection.getId(),
                    resource.provider(), resource.resourceType());
            throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_NOT_POSTGRES_FLEXIBLE_SERVER,
                    Map.of(AzureResourceManagerConstant.FIELD_PROVIDER, resource.provider(),
                            AzureResourceManagerConstant.FIELD_RESOURCE_TYPE, resource.resourceType()));
        }
    }

    /**
     * Ensures the resource is a top-level Azure Backup vault whose parts may go into a Resource
     * Manager path. The provider and type match ignoring case, as Azure treats resource ids.
     *
     * @param connection the connection the read goes through, for the log line
     * @param resource   the parts of the resource id, null for an id that did not parse
     * @throws ValidationException VAL_AZURE_RESOURCE_ID_INVALID if a part is missing or not allowed,
     *                             VAL_AZURE_RESOURCE_NOT_BACKUP_VAULT if it names another type of
     *                             resource
     */
    public void ensureBackupVault(AzureConnection connection, AzureResourceId resource) {
        // Only an id whose every part is safe in a path may reach Azure.
        if (!isPathSafe(resource, false)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_ID_INVALID, connection.getId());
            throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID);
        }
        // Only a backup vault can be followed for its backup instances.
        if (!isOfType(resource, AzureResourceManagerConstant.DATA_PROTECTION_PROVIDER,
                AzureResourceManagerConstant.BACKUP_VAULTS_TYPE)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_NOT_BACKUP_VAULT, connection.getId(),
                    resource.provider(), resource.resourceType());
            throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_NOT_BACKUP_VAULT,
                    Map.of(AzureResourceManagerConstant.FIELD_PROVIDER, resource.provider(),
                            AzureResourceManagerConstant.FIELD_RESOURCE_TYPE, resource.resourceType()));
        }
    }

    /**
     * Ensures the resource is a backup instance inside an Azure Backup vault whose parts may go into a
     * Resource Manager path. The id comes from a stored source, never typed by an admin, so any other
     * form is simply an invalid id.
     *
     * @param connection the connection the read goes through, for the log line
     * @param resource   the parts of the resource id, null for an id that did not parse
     * @throws ValidationException VAL_AZURE_RESOURCE_ID_INVALID if a part is missing or not allowed, or
     *                             it names another type of resource
     */
    public void ensureBackupInstance(AzureConnection connection, AzureResourceId resource) {
        // Only a backup instance id whose every part is safe in a path may reach Azure.
        if (!isPathSafe(resource, true) || !isOfType(resource, AzureResourceManagerConstant.DATA_PROTECTION_PROVIDER,
                AzureResourceManagerConstant.BACKUP_INSTANCES_TYPE)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_NOT_BACKUP_INSTANCE, connection.getId());
            throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID);
        }
    }

    /**
     * Ensures the policy Azure names for a backup instance is a policy inside a backup vault whose
     * parts may go into a Resource Manager path. The id comes from Azure's answer, so another form
     * means the answer is not what it seems.
     *
     * @param connection the connection the read goes through, for the log line
     * @param resource   the parts of the policy id, null for an id that did not parse
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException UPS_AZURE_ARM_UNEXPECTED_RESPONSE if it is not
     *         such a policy
     */
    public void ensureBackupPolicy(AzureConnection connection, AzureResourceId resource) {
        // Only a policy id whose every part is safe in a path may reach Azure.
        if (!isPathSafe(resource, true) || !isOfType(resource, AzureResourceManagerConstant.DATA_PROTECTION_PROVIDER,
                AzureResourceManagerConstant.BACKUP_POLICIES_TYPE)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_NOT_BACKUP_POLICY, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
    }

    /**
     * Ensures the resource a blob backup instance protects is a top-level storage account whose parts
     * may go into a Resource Manager path. The id comes from Azure's answer, so another form means the
     * answer is not what it seems.
     *
     * @param connection the connection the read goes through, for the log line
     * @param resource   the parts of the protected resource's id, null for an id that did not parse
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException UPS_AZURE_ARM_UNEXPECTED_RESPONSE if it is not
     *         a storage account
     */
    public void ensureStorageAccount(AzureConnection connection, AzureResourceId resource) {
        // Only a storage account id whose every part is safe in a path may reach Azure.
        if (!isPathSafe(resource, false) || !isOfType(resource, AzureResourceManagerConstant.STORAGE_PROVIDER,
                AzureResourceManagerConstant.STORAGE_ACCOUNTS_TYPE)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AzureConnectionExceptionLogConstant.RESOURCE_NOT_STORAGE_ACCOUNT, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
    }

    /**
     * Tells whether every part of a resource id is present and safe in a path, and whether it is a
     * resource inside another exactly when one is expected.
     */
    private static boolean isPathSafe(AzureResourceId resource, boolean insideAnotherResource) {
        // An id that did not parse, or names no subscription, is not safe.
        if (resource == null || resource.subscriptionId() == null) {
            return false;
        }
        // A resource inside another needs a safe parent name; a top-level one has none.
        if (insideAnotherResource) {
            if (!AzureResourceIdParser.isValidSegment(resource.parentName())) {
                return false;
            }
        } else if (resource.parentName() != null) {
            return false;
        }
        return AzureResourceIdParser.isValidSegment(resource.resourceGroup())
                && AzureResourceIdParser.isValidSegment(resource.provider())
                && isValidType(resource.resourceType())
                && AzureResourceIdParser.isValidSegment(resource.name());
    }

    /**
     * Tells whether a resource type is safe, also one of a resource inside another, such as
     * backupVaults/backupInstances, whose every part is checked on its own.
     */
    private static boolean isValidType(String resourceType) {
        // A missing type is not safe.
        if (resourceType == null) {
            return false;
        }
        // Every part between the separators must be a safe segment.
        for (String part : resourceType.split(AzureResourceManagerConstant.RESOURCE_ID_SEPARATOR, -1)) {
            // One unsafe part makes the whole type unsafe.
            if (!AzureResourceIdParser.isValidSegment(part)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether a resource has the given provider and type, ignoring case as Azure does.
     */
    private static boolean isOfType(AzureResourceId resource, String provider, String resourceType) {
        return provider.equalsIgnoreCase(resource.provider()) && resourceType.equalsIgnoreCase(resource.resourceType());
    }

    /**
     * Logs a taken name and builds the conflict the client shows on the name field.
     */
    private ConflictException nameTaken(UUID organizationId, String name) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                AzureConnectionExceptionLogConstant.CONNECTION_NAME_DUPLICATE, organizationId, name);
        return new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NAME_DUPLICATE,
                Map.of(AzureConnectionConstant.FIELD_NAME, name));
    }

    /**
     * Logs an identity the organization already connects and builds the conflict the client shows
     * on the client id field.
     */
    private ConflictException identityTaken(UUID organizationId, UUID tenantId, UUID clientId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                AzureConnectionExceptionLogConstant.CONNECTION_IDENTITY_DUPLICATE, organizationId, tenantId, clientId);
        return new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_IDENTITY_DUPLICATE,
                Map.of(AzureConnectionConstant.FIELD_TENANT_ID, tenantId, AzureConnectionConstant.FIELD_CLIENT_ID,
                        clientId));
    }
}
