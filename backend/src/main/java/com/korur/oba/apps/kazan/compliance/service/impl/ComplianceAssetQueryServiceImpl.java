package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;

/**
 * Purpose:
 * Implements the asset reads of {@link ComplianceAssetQueryService}.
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
@Transactional(readOnly = true)
public class ComplianceAssetQueryServiceImpl implements ComplianceAssetQueryService {

    /**
     * Purpose:
     * Answers {@link ComplianceAssetQueryService#listAssets} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search, key, category and status filters and the sort
     * @return the matching assets
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    public List<ComplianceAssetListResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceAssetQueryService#toDetailResponse} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param asset the asset
     * @return the detail response
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    public ComplianceAssetDetailResponse toDetailResponse(UUID organizationId, ComplianceAsset asset) {
        throw new NotImplementedException();
    }
}
