package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlAssetService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Placeholder of the control asset link writes: every method answers 501 with GEN_INT_006, so the
 * endpoints exist with their paths, payloads and access rules while their logic
 * is built, and a call never reaches made-up data.
 */
@Service
public class ComplianceControlAssetServiceImpl implements ComplianceControlAssetService {

    @Override
    @Transactional
    public List<ComplianceAssetSummaryResponse> setControlAssets(User user, UUID organizationId,
            UUID controlId, ComplianceControlAssetsRequest request) {
        throw new NotImplementedException();
    }
}
