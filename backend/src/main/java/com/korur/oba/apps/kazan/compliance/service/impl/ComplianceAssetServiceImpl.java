package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements the asset writes of {@link ComplianceAssetService}.
 *
 * Bigger picture:
 * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
 * access rule and payloads and a call never reaches made-up data. The contract of every method is on
 * the interface.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
public class ComplianceAssetServiceImpl implements ComplianceAssetService {

    /**
     * Purpose:
     * Answers {@link ComplianceAssetService#createAsset} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields of the asset
     * @return the created asset
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceAssetDetailResponse createAsset(User user, UUID organizationId,
            ComplianceAssetCreateRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceAssetService#updateAsset} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param assetId the asset
     * @param request the new fields and the version they are based on
     * @return the updated asset
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceAssetDetailResponse updateAsset(User user, UUID organizationId, UUID assetId,
            ComplianceAssetUpdateRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceAssetService#deleteAsset} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param assetId the asset
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public void deleteAsset(User user, UUID organizationId, UUID assetId) {
        throw new NotImplementedException();
    }
}
