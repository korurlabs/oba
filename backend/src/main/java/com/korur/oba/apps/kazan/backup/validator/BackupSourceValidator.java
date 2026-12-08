package com.korur.oba.apps.kazan.backup.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.constant.BackupSourceExceptionLogConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.helper.AzureResourceIdParser;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for backup source lookups by ID and the rules of a new source that belong to Kazan:
 * an active asset of the kind the system backs up, one live source per asset and per name in the
 * organization. The connection and the subscription of the asset's resource id are checked by
 * connect/azure through
 * {@link com.korur.oba.connect.azure.service.AzureConnectionQueryService#getReadablePostgresFlexibleServer}.
 * Assets are read through {@link ComplianceAssetQueryService}, never the compliance repositories.
 */
@Component
@RequiredArgsConstructor
public class BackupSourceValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceValidator.class);

    private final BackupSourceRepository sourceRepository;

    // Tells whether live compliance evidence cites a run of a source, which blocks its delete.
    private final ComplianceEvidenceQueryService evidenceQueryService;

    // Reads the asset a new source names, and the asset of an Azure resource id older clients send.
    private final ComplianceAssetQueryService assetQueryService;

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
     * Purpose:
     * Ensures a new source names an asset it may follow, and returns that asset.
     *
     * Bigger picture:
     * A source is read in Azure through its asset, so the asset must be of the organization, ACTIVE and of the type
     * the system backs up; its review state does not matter, so a find waiting for review can be followed. The
     * request names the asset by ID, or, for older clients, by the Azure resource id, which is matched lower case
     * against the asset's external id. Both forms answer the same refusal, so a foreign asset never leaks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param request        the create request, with exactly one of assetId and resourceId
     * @param system         the system of the new source
     * @return the asset to follow
     * @throws ValidationException VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE if no such asset may be followed
     */
    public ComplianceAsset ensureAssetFollowable(UUID organizationId, BackupSourceRequest request,
                                                 BackupSystem system) {
        ComplianceAsset asset = findNamedAsset(organizationId, request, system);
        // An active asset of the kind the system backs up can be followed.
        if (isFollowable(asset, system)) {
            return asset;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, BackupSourceExceptionLogConstant.ASSET_NOT_FOLLOWABLE,
                request.assetId(), organizationId, system);
        throw new ValidationException(ExceptionDomainKazanError.VAL_BACKUP_SOURCE_ASSET_NOT_FOLLOWABLE,
                describeTheNamedAsset(request));
    }

    /**
     * Purpose:
     * Ensures no live source of the organization follows the asset yet.
     *
     * Bigger picture:
     * One live source per asset, which the unique index on the asset backs against a concurrent write. A source
     * discovery has not matched yet still holds the resource by its own id, case ignored, so it counts too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param asset          the asset to follow
     * @throws ConflictException STA_BACKUP_SOURCE_RESOURCE_DUPLICATE if a live source already follows it
     */
    public void ensureAssetIsFree(UUID organizationId, ComplianceAsset asset) {
        // A source already linked to the asset, or one not matched yet that holds the same resource id.
        if (sourceRepository.existsByOrganizationIdAndAssetId(organizationId, asset.getId())
                || sourceRepository.existsByOrganizationIdAndResourceIdIgnoreCase(organizationId,
                asset.getExternalId())) {
            throw assetTaken(organizationId, asset.getId());
        }
    }

    /**
     * Logs a followed asset and builds the conflict the client shows on the asset field.
     *
     * @param organizationId organization of the request
     * @param assetId        the asset
     * @return the conflict to throw
     */
    public ConflictException assetTaken(UUID organizationId, UUID assetId) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, BackupSourceExceptionLogConstant.ASSET_DUPLICATE,
                assetId, organizationId);
        return new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE,
                Map.of(BackupSourceConstant.FIELD_ASSET_ID, assetId));
    }

    /**
     * Purpose:
     * Ensures the asset of a source holds an Azure resource id a check can read, and returns its parts.
     *
     * Bigger picture:
     * Every Azure read of a linked source uses the asset's id. An id that does not parse, or an asset the source
     * no longer finds, is refused like a malformed id, so the check stores the refusal on the source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the linked source
     * @param asset  its asset, or null when it could not be read
     * @return the parts of the asset's resource id
     * @throws ValidationException VAL_AZURE_RESOURCE_ID_INVALID if the asset holds no readable id
     */
    public AzureResourceId ensureAssetResourceIdReadable(BackupSource source, ComplianceAsset asset) {
        AzureResourceId resource = parseTheAssetResourceId(asset);
        // The asset's id names a resource Azure can be asked for.
        if (resource != null) {
            return resource;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                BackupSourceExceptionLogConstant.ASSET_RESOURCE_ID_UNREADABLE, source.getId(), source.getAssetId());
        throw new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID);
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

    /**
     * Purpose:
     * Finds the asset a create request names, by its ID or by the Azure resource id older clients send.
     *
     * Bigger picture:
     * Azure ids are stored lower case on the asset, so the resource id is trimmed and lower-cased before the match,
     * and only the asset type of the system is matched.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param request        the create request
     * @param system         the system of the new source
     * @return the asset, or null when the organization has none so named
     */
    private ComplianceAsset findNamedAsset(UUID organizationId, BackupSourceRequest request, BackupSystem system) {
        // The asset named by its ID.
        if (request.assetId() != null) {
            return assetQueryService.getEntitiesByIds(organizationId, List.of(request.assetId()))
                    .get(request.assetId());
        }
        String externalId = request.resourceId().strip().toLowerCase(Locale.ROOT);
        return assetQueryService.getEntitiesByExternalIds(organizationId, List.of(externalId),
                List.of(system.getAssetResourceType())).get(externalId);
    }

    /**
     * Purpose:
     * Whether an asset may be followed by a source of the system.
     *
     * Bigger picture:
     * A retired asset is no longer in use, and an asset of another type is not the resource the system reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset  the asset, or null
     * @param system the system of the new source
     * @return true when the asset exists, is ACTIVE and has the system's asset type
     */
    private static boolean isFollowable(ComplianceAsset asset, BackupSystem system) {
        // No asset of the organization was named.
        if (asset == null) {
            return false;
        }
        return asset.getStatus() == ComplianceAssetStatus.ACTIVE
                && asset.getResourceType() == system.getAssetResourceType();
    }

    /**
     * Purpose:
     * The field and value of a refused create, as the client sent them.
     *
     * Bigger picture:
     * The refusal points at the field the client filled, never at what the organization has.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request the create request
     * @return the error values
     */
    private static Map<String, Object> describeTheNamedAsset(BackupSourceRequest request) {
        // The asset was named by its ID.
        if (request.assetId() != null) {
            return Map.of(BackupSourceConstant.FIELD_ASSET_ID, request.assetId());
        }
        return Map.of(BackupSourceConstant.FIELD_RESOURCE_ID, request.resourceId());
    }

    /**
     * Purpose:
     * The parts of the asset's Azure resource id.
     *
     * Bigger picture:
     * A missing asset has no id to read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset the asset, or null
     * @return the parts, or null when there is no readable id
     */
    private static AzureResourceId parseTheAssetResourceId(ComplianceAsset asset) {
        // An asset the source no longer finds holds no id.
        if (asset == null) {
            return null;
        }
        return AzureResourceIdParser.parse(asset.getExternalId()).orElse(null);
    }
}
