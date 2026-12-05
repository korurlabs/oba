package com.korur.oba.apps.kazan.backup.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.constant.BackupSourceExceptionLogConstant;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.exception.ExceptionDomainBackupError;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.helper.AzureResourceIdParser;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for backup source lookups by ID and the rules of a new source: a CONNECTED connection
 * of the organization, the resource id of a PostgreSQL flexible server in a subscription the
 * connection can read, and one source per resource and per name in the organization.
 */
@Component
@RequiredArgsConstructor
public class BackupSourceValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceValidator.class);

    private final BackupSourceRepository sourceRepository;
    private final AzureConnectionQueryService connectionQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures the organization has the source and returns it. A source of another organization is
     * a missing one, so its existence does not leak.
     *
     * @param organizationId organization of the request
     * @param sourceId       ID of the source
     * @return the source
     * @throws NotFoundException if the organization has no source with the ID
     */
    public BackupSource ensureSourceExists(UUID organizationId, UUID sourceId) {
        return sourceRepository.findByIdAndOrganizationId(sourceId, organizationId)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                            BackupSourceExceptionLogConstant.SOURCE_NOT_FOUND, sourceId, organizationId);
                    return new NotFoundException(ExceptionDomainBackupError.NOT_BACKUP_SOURCE_FOUND,
                            Map.of(BackupSourceConstant.FIELD_SOURCE_ID, sourceId));
                });
    }

    /**
     * Ensures the connection belongs to the organization and is CONNECTED. A connection of another
     * organization reads as not connected, so its existence does not leak.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @throws ConflictException if the organization has no CONNECTED connection with the ID
     */
    public void ensureConnectionConnected(UUID organizationId, UUID connectionId) {
        if (!connectionQueryService.isConnected(organizationId, connectionId)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    BackupSourceExceptionLogConstant.CONNECTION_NOT_CONNECTED, connectionId, organizationId);
            throw new ConflictException(ExceptionDomainBackupError.STA_BACKUP_CONNECTION_NOT_CONNECTED,
                    Map.of(BackupSourceConstant.FIELD_CONNECTION_ID, connectionId));
        }
    }

    /**
     * Parses the resource id and ensures it names a PostgreSQL flexible server, provider and type
     * compared case ignored as Azure does.
     *
     * @param organizationId organization of the request
     * @param resourceId     the resource id, trimmed
     * @return the parts of the resource id
     * @throws ValidationException if the id is malformed or names another kind of resource
     */
    public AzureResourceId ensurePostgresFlexibleServer(UUID organizationId, String resourceId) {
        return AzureResourceIdParser.parse(resourceId)
                .filter(BackupSourceValidator::isPostgresFlexibleServer)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                            BackupSourceExceptionLogConstant.RESOURCE_ID_INVALID, organizationId);
                    return new ValidationException(ExceptionDomainBackupError.VAL_BACKUP_SOURCE_RESOURCE_ID_INVALID,
                            Map.of(BackupSourceConstant.FIELD_RESOURCE_ID, resourceId));
                });
    }

    /**
     * Ensures the identity of the connection could read the subscription at its last check.
     *
     * @param organizationId organization of the request
     * @param connectionId   ID of the connection
     * @param subscriptionId the subscription of the resource
     * @throws ConflictException if the subscription is not listed on the connection
     */
    public void ensureSubscriptionListed(UUID organizationId, UUID connectionId, UUID subscriptionId) {
        if (!connectionQueryService.isSubscriptionListed(organizationId, connectionId, subscriptionId)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    BackupSourceExceptionLogConstant.SUBSCRIPTION_NOT_LISTED, subscriptionId, connectionId,
                    organizationId);
            throw new ConflictException(ExceptionDomainBackupError.STA_BACKUP_SUBSCRIPTION_NOT_LISTED,
                    Map.of(BackupSourceConstant.FIELD_SUBSCRIPTION_ID, subscriptionId));
        }
    }

    /**
     * Ensures the organization does not follow the resource yet, case ignored. The unique index
     * on (organization_id, lower(resource_id)) backs this check against a concurrent write.
     *
     * @param organizationId organization of the request
     * @param resourceId     the resource id, trimmed
     * @throws ConflictException if the organization already has a source for the resource
     */
    public void ensureResourceIsNew(UUID organizationId, String resourceId) {
        if (sourceRepository.existsByOrganizationIdAndResourceIdIgnoreCase(organizationId, resourceId)) {
            throw resourceTaken(organizationId, resourceId);
        }
    }

    /**
     * Ensures no source of the organization has the name yet. The unique constraint on
     * (organization_id, name) backs this check against a concurrent write.
     *
     * @param organizationId organization of the request
     * @param name           name of the new source
     * @throws ConflictException if the organization already has a source with the name
     */
    public void ensureNameIsUnique(UUID organizationId, String name) {
        if (sourceRepository.existsByOrganizationIdAndName(organizationId, name)) {
            throw nameTaken(organizationId, name);
        }
    }

    /**
     * Logs a followed resource and builds the conflict the client shows on the resource id field.
     *
     * @param organizationId organization of the request
     * @param resourceId     the resource id
     * @return the conflict to throw
     */
    public ConflictException resourceTaken(UUID organizationId, String resourceId) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, BackupSourceExceptionLogConstant.RESOURCE_DUPLICATE,
                organizationId);
        return new ConflictException(ExceptionDomainBackupError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE,
                Map.of(BackupSourceConstant.FIELD_RESOURCE_ID, resourceId));
    }

    /**
     * Logs a taken name and builds the conflict the client shows on the name field.
     *
     * @param organizationId organization of the request
     * @param name           the name
     * @return the conflict to throw
     */
    public ConflictException nameTaken(UUID organizationId, String name) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, BackupSourceExceptionLogConstant.NAME_DUPLICATE,
                name, organizationId);
        return new ConflictException(ExceptionDomainBackupError.STA_BACKUP_SOURCE_NAME_DUPLICATE,
                Map.of(BackupSourceConstant.FIELD_NAME, name));
    }

    /**
     * Tells whether the parts name a top-level PostgreSQL flexible server.
     */
    private static boolean isPostgresFlexibleServer(AzureResourceId resource) {
        return resource.parentName() == null
                && BackupSourceConstant.AZURE_POSTGRES_PROVIDER.equalsIgnoreCase(resource.provider())
                && BackupSourceConstant.AZURE_POSTGRES_FLEXIBLE_SERVER_TYPE.equalsIgnoreCase(resource.resourceType());
    }
}
