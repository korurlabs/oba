package com.korur.oba.apps.kazan.backup.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.connect.azure.dto.AzureResourceId;

/**
 * Purpose:
 * Reads the compliance assets backup sources are read through: the assets and their summaries for the
 * responses, and the Azure resource a check of a PostgreSQL source reads.
 *
 * Bigger picture:
 * The asset is the only source of truth for a linked source's Azure resource id, so the list, the detail
 * and the check all read it here, through {@link ComplianceAssetQueryService} and never the compliance
 * repositories. A list reads its assets in one query per kind, whatever its length. A source discovery has
 * not matched yet has no asset and falls back to its own copied fields.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class BackupSourceAssetReader {

    // Reads the assets and their summaries of the organization.
    private final ComplianceAssetQueryService assetQueryService;

    // Builds the resource id of a source not matched yet from its own fields.
    private final BackupSourceMapper sourceMapper;

    // Refuses an asset whose Azure id cannot be read.
    private final BackupSourceValidator sourceValidator;

    /**
     * Purpose:
     * Reads the assets of the sources, by asset id.
     *
     * Bigger picture:
     * One query for all sources; a source not matched yet adds nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the sources
     * @param sources        the sources
     * @return the assets by asset id
     */
    public Map<UUID, ComplianceAsset> readAssetsOf(UUID organizationId, Collection<BackupSource> sources) {
        // The assets the sources point to, each once.
        Set<UUID> assetIds = selectAssetsOfTheSources(sources);
        // The organization's assets among them.
        return assetQueryService.getEntitiesByIds(organizationId, assetIds);
    }

    /**
     * Purpose:
     * Reads the summaries of the sources' assets, with their key and criticality, by asset id.
     *
     * Bigger picture:
     * One query for all sources; a source not matched yet adds nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the sources
     * @param sources        the sources
     * @return the summaries by asset id
     */
    public Map<UUID, ComplianceAssetSummaryResponse> readAssetSummariesOf(UUID organizationId,
                                                                          Collection<BackupSource> sources) {
        // The assets the sources point to, each once.
        Set<UUID> assetIds = selectAssetsOfTheSources(sources);
        // Their summaries as the compliance domain builds them.
        return assetQueryService.getAssetSummariesByIds(organizationId, assetIds);
    }

    /**
     * Purpose:
     * The Azure resource a check of a PostgreSQL source reads.
     *
     * Bigger picture:
     * A linked source is read by its asset's id; a source not matched yet by its own copied parts. An asset id
     * that does not parse is refused as a malformed resource id, which the check stores on the source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the PostgreSQL source
     * @return the parts of the server's resource id
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException VAL_AZURE_RESOURCE_ID_INVALID
     *         if the source's asset holds no readable id
     */
    public AzureResourceId postgresServerOf(BackupSource source) {
        // The asset of a linked source, read in the source's organization; none for a source not matched yet.
        ComplianceAsset asset = findAssetOfTheSource(source);
        // The asset's Azure id for a linked source, the source's own parts otherwise.
        return selectServerToRead(source, asset);
    }

    /**
     * Purpose:
     * Reads the asset of one source.
     *
     * Bigger picture:
     * The source's organization scopes the read, so a source can never be read through another organization's
     * asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the source
     * @return the asset, or null for a source not matched yet or an asset that cannot be read
     */
    private ComplianceAsset findAssetOfTheSource(BackupSource source) {
        // A source not matched yet has no asset to read.
        if (source.getAssetId() == null) {
            return null;
        }
        return assetQueryService.getEntitiesByIds(source.getOrganizationId(), List.of(source.getAssetId()))
                .get(source.getAssetId());
    }

    /**
     * Purpose:
     * The resource id parts a check reads for the source.
     *
     * Bigger picture:
     * The asset is the only source of truth for a linked source; the copied parts serve only a source not matched
     * yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the PostgreSQL source
     * @param asset  its asset, or null
     * @return the resource id parts
     */
    private AzureResourceId selectServerToRead(BackupSource source, ComplianceAsset asset) {
        // A source not matched yet is read by its own parts.
        if (source.getAssetId() == null) {
            return sourceMapper.toResourceId(source);
        }
        return sourceValidator.ensureAssetResourceIdReadable(source, asset);
    }

    /**
     * Purpose:
     * The assets the sources point to, each once, in the order of the sources.
     *
     * Bigger picture:
     * Several reads of one asset would cost the same query again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sources the sources
     * @return the asset ids
     */
    private static Set<UUID> selectAssetsOfTheSources(Collection<BackupSource> sources) {
        Set<UUID> assetIds = new LinkedHashSet<>();
        // Note the asset of every source that has one.
        for (BackupSource source : sources) {
            if (source.getAssetId() != null) {
                assetIds.add(source.getAssetId());
            }
        }
        return assetIds;
    }
}
