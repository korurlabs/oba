package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Placeholder of the asset writes: every method answers 501 with GEN_INT_006, so the
 * endpoints exist with their paths, payloads and access rules while their logic
 * is built, and a call never reaches made-up data.
 */
@Service
public class ComplianceAssetServiceImpl implements ComplianceAssetService {

    @Override
    @Transactional
    public ComplianceAssetResponse createAsset(User user, UUID organizationId, ComplianceAssetRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public ComplianceAssetResponse updateAsset(User user, UUID organizationId, UUID assetId,
            ComplianceAssetRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public void deleteAsset(User user, UUID organizationId, UUID assetId) {
        throw new NotImplementedException();
    }
}
