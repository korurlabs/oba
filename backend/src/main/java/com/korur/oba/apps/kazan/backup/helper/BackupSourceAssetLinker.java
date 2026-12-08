package com.korur.oba.apps.kazan.backup.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupSourceServiceLogConstant.SOURCE_LINKED_TO_ASSET;

import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Links a source that discovery had not matched to its asset, once discovery has found that asset.
 *
 * Bigger picture:
 * Sources followed before their resource was discovered keep their own Azure resource id until an asset
 * with that id, lower case, and the type of the source's system exists. Every check calls this after it
 * locked the source, so the list of unmatched sources drains as discovery runs, and the copied fields can be
 * dropped once it is empty. Like the first link, it takes the asset in any status or review state, and
 * never one another live source already follows, since one live source reads an asset.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class BackupSourceAssetLinker {

    // Tags every log line of this helper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceAssetLinker.class);

    // Finds the asset of a resource id.
    private final ComplianceAssetQueryService assetQueryService;

    // Tells whether another live source already follows the asset.
    private final BackupSourceRepository sourceRepository;

    // Records each link.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Links a locked source to its asset when it has none yet and discovery has found it.
     *
     * Bigger picture:
     * The caller stores the source afterwards in the same transaction, so the link is written with the check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the locked source
     * @return true when this call linked the source
     */
    public boolean linkWhenUnlinked(BackupSource source) {
        // The asset discovery found for an unlinked source's own resource id, when no other live source holds it.
        ComplianceAsset asset = findFreeAssetOfAnUnlinkedSource(source);
        // Link the source to that asset, when there is one.
        return linkToTheAsset(source, asset);
    }

    /**
     * Purpose:
     * The asset an unlinked source should point to.
     *
     * Bigger picture:
     * Azure ids are stored lower case on the asset, and only the asset type of the source's system matches.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the source
     * @return the asset, or null when the source is linked already, discovery has not found the resource, or
     *         another live source follows the asset
     */
    private ComplianceAsset findFreeAssetOfAnUnlinkedSource(BackupSource source) {
        // A linked source, or one without its own id, has nothing to match.
        if (source.getAssetId() != null || source.getResourceId() == null) {
            return null;
        }
        String externalId = source.getResourceId().strip().toLowerCase(Locale.ROOT);
        ComplianceAsset asset = assetQueryService.getEntitiesByExternalIds(source.getOrganizationId(),
                List.of(externalId), List.of(source.getSystem().getAssetResourceType())).get(externalId);
        // Discovery has not found the resource yet.
        if (asset == null) {
            return null;
        }
        // Another live source follows the asset already.
        if (sourceRepository.existsByOrganizationIdAndAssetId(source.getOrganizationId(), asset.getId())) {
            return null;
        }
        return asset;
    }

    /**
     * Purpose:
     * Points the source to the asset.
     *
     * Bigger picture:
     * The link is logged, so an operator sees the list of unmatched sources drain.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the source
     * @param asset  the asset, or null when there is none to link
     * @return true when the source was linked
     */
    private boolean linkToTheAsset(BackupSource source, ComplianceAsset asset) {
        // Nothing to link.
        if (asset == null) {
            return false;
        }
        source.setAssetId(asset.getId());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_LINKED_TO_ASSET, source.getId(),
                source.getOrganizationId(), asset.getId());
        return true;
    }
}
