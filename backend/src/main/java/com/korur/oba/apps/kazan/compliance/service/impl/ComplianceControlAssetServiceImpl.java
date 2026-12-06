package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlAssetServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceLinkReplacement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlAssetService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceControlAssetService}: replaces the assets a control
 * protects.
 *
 * Bigger picture:
 * Only the join table and the control's version change, never a column the scoring
 * reads, so the write needs no scoring lock and the compliance score stays as it is.
 * The control is read with a row lock and its version checked, so two admins who
 * replace the same control's assets cannot overwrite each other unseen. The
 * organization ADMIN role is checked once per request by the access interceptor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlAssetServiceImpl implements ComplianceControlAssetService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlAssetServiceImpl.class);

    // Saves the control with its new asset links.
    private final ComplianceControlRepository controlRepository;

    // Loads the organization's control with a row lock and checks the version the client read.
    private final ComplianceControlValidator controlValidator;

    // Resolves the requested asset IDs and applies them to the control's asset set.
    private final ComplianceControlMapperHelper controlMapperHelper;

    // Builds the asset summaries the replace answers with.
    private final ComplianceAssetMapper assetMapper;

    // Derives each asset's criticality for its summary.
    private final ComplianceAssetCriticalityCalculator criticalityCalculator;

    // Records each replace for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Replaces the assets a control of the organization protects with the given list.
     *
     * Step 1 - Load the locked control and check its version:
     * The organization's control is read with a row lock through
     * {@link ComplianceControlValidator#ensureControlExistsForUpdate}, so two replaces of
     * the same control run one after the other. The version the client read must be the
     * stored one, checked by {@link ComplianceControlValidator#ensureVersion}; a change
     * of the links bumps the version, so the second of two replaces based on the same
     * version is refused with 409 instead of silently dropping the first one's links.
     *
     * Step 2 - Replace the assets and save:
     * One {@link ComplianceControlMapperHelper#replaceAssets} call resolves the IDs,
     * which must all name assets of the organization or the whole replace is refused
     * naming the foreign IDs, and changes the control's asset set to exactly those
     * assets. The control is saved and flushed, so the bumped version is written now.
     *
     * Step 3 - Log and answer:
     * The counts are logged, and the answer lists the new assets with their
     * criticality in number order, so the control detail updates without a second read.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the IDs of the assets the control protects from now on, and the control version they are
     *                       based on
     * @return the assets the control protects
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has no
     *         control with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the control changed since
     *         the client read it
     */
    @Override
    @Transactional
    public List<ComplianceAssetSummaryResponse> setControlAssets(User user, UUID organizationId, UUID controlId,
                                                                 ComplianceControlAssetsRequest request) {
        // 1. Load the locked control and check its version
        ComplianceControl control = controlValidator.ensureControlExistsForUpdate(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());

        // 2. Replace the assets and save
        ComplianceLinkReplacement<ComplianceAsset> change = controlMapperHelper.replaceAssets(organizationId, control,
                request.assetIds());
        controlRepository.saveAndFlush(control);

        // 3. Log the counts and answer with the new assets
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_ASSETS_SET, controlId, organizationId,
                change.linked().size(), change.added(), change.removed());

        List<ComplianceAssetSummaryResponse> responses = new ArrayList<>();
        // Goal: the control detail shows the assets it protects without a second read.
        // Each linked asset becomes one summary with its criticality, in number order.
        for (ComplianceAsset asset : change.linked()) {
            responses.add(assetMapper.toAssetSummary(asset, criticalityCalculator.criticalityOf(
                    asset.getConfidentiality(), asset.getIntegrity(), asset.getAvailability())));
        }
        return responses;
    }
}
