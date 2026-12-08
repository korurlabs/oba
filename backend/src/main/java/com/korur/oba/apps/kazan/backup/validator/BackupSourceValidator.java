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
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for backup source lookups by ID and the rules of a new source that belong to Kazan:
 * one source per resource and per name in the organization. The connection, the resource id and
 * the subscription are checked by connect/azure through
 * {@link com.korur.oba.connect.azure.service.AzureConnectionQueryService#getReadablePostgresFlexibleServer}.
 */
@Component
@RequiredArgsConstructor
public class BackupSourceValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceValidator.class);

    private final BackupSourceRepository sourceRepository;

    // Tells whether live compliance evidence cites a run of a source, which blocks its delete.
    private final ComplianceEvidenceQueryService evidenceQueryService;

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
                    return new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND,
                            Map.of(BackupSourceConstant.FIELD_SOURCE_ID, sourceId));
                });
    }

    /**
     * Purpose:
     * Ensures a source is still followed when a check of it is stored, and returns it.
     *
     * Bigger picture:
     * Azure is read with no transaction open, so an admin may remove the source meanwhile. The caller locks the
     * source row first, so a removal either finished before this check and is refused here, or waits until the
     * check is stored. The lookup takes no organization, because the hourly check holds only the source id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId ID of the source
     * @return the source
     * @throws NotFoundException if the source was removed
     */
    public BackupSource ensureSourceStillFollowed(UUID sourceId) {
        return sourceRepository.findById(sourceId)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                            BackupSourceExceptionLogConstant.SOURCE_NO_LONGER_FOLLOWED, sourceId);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND,
                            Map.of(BackupSourceConstant.FIELD_SOURCE_ID, sourceId));
                });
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
        return new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE,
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
        return new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_NAME_DUPLICATE,
                Map.of(BackupSourceConstant.FIELD_NAME, name));
    }

    /**
     * Purpose:
     * Ensures the source may be deleted: no live compliance evidence of the organization
     * refers to one of its runs.
     *
     * Bigger picture:
     * The runs are soft deleted with the source, and live evidence of type BACKUP_RUN
     * must keep a run that reads. Deleted evidence does not count: it keeps pointing at
     * the hidden run, whose row stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param sourceId       ID of the source
     * @throws ConflictException if evidence refers to a run of the source
     */
    public void ensureSourceDeletable(UUID organizationId, UUID sourceId) {
        if (!evidenceQueryService.isBackupSourceInUse(organizationId, sourceId)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, BackupSourceExceptionLogConstant.SOURCE_HAS_EVIDENCE,
                sourceId, organizationId);
        throw new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_HAS_EVIDENCE,
                Map.of(BackupSourceConstant.FIELD_SOURCE_ID, sourceId));
    }
}
