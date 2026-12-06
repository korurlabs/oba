package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for asset lookups, the retirement rule and the delete rule of an asset.
 */
@Component
@RequiredArgsConstructor
public class ComplianceAssetValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceAssetValidator.class);

    private final ComplianceAssetRepository assetRepository;
    private final ComplianceRiskRepository riskRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the organization has the asset and returns it. An asset of another
     * organization is a missing one, so its existence does not leak.
     *
     * @param organizationId organization of the request
     * @param assetId        ID of the asset
     * @return the asset
     * @throws NotFoundException if the organization has no asset with the ID
     */
    public ComplianceAsset ensureAssetExists(UUID organizationId, UUID assetId) {
        Optional<ComplianceAsset> asset = assetRepository.findByIdAndOrganizationId(assetId, organizationId);
        if (asset.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_NOT_FOUND,
                    assetId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND,
                    Map.of(ComplianceAssetConstant.FIELD_ASSET_ID, assetId));
        }
        return asset.get();
    }

    /**
     * Ensures every ID is an asset of the organization and returns those assets by
     * number. Duplicate IDs count once.
     *
     * @param organizationId organization of the request
     * @param assetIds       the asset IDs
     * @return the assets, by number; empty for no IDs
     * @throws ValidationException if an ID is no asset of the organization, naming the IDs
     */
    public List<ComplianceAsset> ensureAssetsExist(UUID organizationId, Collection<UUID> assetIds) {
        Set<UUID> wanted = new LinkedHashSet<>(assetIds);
        List<ComplianceAsset> assets = new ArrayList<>();
        if (wanted.isEmpty()) {
            return assets;
        }
        assets = assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted);
        if (assets.size() == wanted.size()) {
            return assets;
        }

        for (ComplianceAsset asset : assets) {
            wanted.remove(asset.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSETS_NOT_FOUND,
                wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND,
                Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, new ArrayList<>(wanted)));
    }

    /**
     * Ensures a retired asset has a retirement reason and an active asset none, the
     * rule the database check also enforces.
     *
     * @param status           the status the asset will have
     * @param retirementReason the stripped reason, null when none or blank
     * @throws ValidationException if the reason does not match the status
     */
    public void validateRetirement(ComplianceAssetStatus status, String retirementReason) {
        boolean retired = status == ComplianceAssetStatus.RETIRED;
        boolean reasonGiven = retirementReason != null;
        if (retired == reasonGiven) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceAssetExceptionLogConstant.ASSET_RETIREMENT_INCONSISTENT, status, reasonGiven);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT,
                Map.of(ComplianceAssetConstant.FIELD_STATUS, status));
    }

    /**
     * Ensures the asset may be deleted: it was made by hand, since a discovered asset
     * would come back with the next sync and is reviewed as IGNORED instead, and no risk
     * of its organization links to it, since a risk needs an asset. An asset still in
     * use as a risk scenario can be retired instead. Other delete rules join here, so
     * the asset service has one place to ask.
     *
     * @param asset the asset to delete
     * @throws ConflictException if the asset was discovered, or if risks link to it,
     *                           naming their keys
     */
    public void ensureDeletable(ComplianceAsset asset) {
        if (asset.getSource() != ComplianceAssetSource.MANUAL) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_DISCOVERED,
                    asset.getId(), asset.getOrganizationId(), asset.getSource());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_DISCOVERED);
        }
        List<ComplianceRisk> risks = riskRepository.findByOrganizationIdAndAssets_Id(asset.getOrganizationId(),
                asset.getId());
        if (risks.isEmpty()) {
            return;
        }
        List<String> riskKeys = new ArrayList<>();
        for (ComplianceRisk risk : risks) {
            riskKeys.add(risk.getKey());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceAssetExceptionLogConstant.ASSET_HAS_RISKS,
                asset.getId(), asset.getOrganizationId(), riskKeys);
        throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS,
                Map.of(ComplianceAssetConstant.FIELD_RISK_KEYS, riskKeys));
    }
}
