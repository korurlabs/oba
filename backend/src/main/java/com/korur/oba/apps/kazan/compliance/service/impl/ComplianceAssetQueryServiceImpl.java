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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;

/**
 * Placeholder of the asset reads: every method answers 501 with GEN_INT_006, so the
 * endpoints exist with their paths, payloads and access rules while their logic
 * is built, and a call never reaches made-up data.
 */
@Service
@Transactional(readOnly = true)
public class ComplianceAssetQueryServiceImpl implements ComplianceAssetQueryService {

    @Override
    public List<ComplianceAssetResponse> listAssets(UUID organizationId, ComplianceAssetQueryRequest query) {
        throw new NotImplementedException();
    }

    @Override
    public ComplianceAssetResponse toResponse(UUID organizationId, ComplianceAsset asset) {
        throw new NotImplementedException();
    }
}
