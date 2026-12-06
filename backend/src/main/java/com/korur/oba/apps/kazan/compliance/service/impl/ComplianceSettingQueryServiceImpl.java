package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;

/**
 * Implementation of compliance setting read operations.
 *
 * All methods run within a read-only transaction, or join the caller's. An
 * organization without a settings row reads as an unsaved row, so the default
 * prefix lives in one place, the entity's default.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceSettingQueryServiceImpl implements ComplianceSettingQueryService {

    private final ComplianceSettingRepository settingRepository;
    private final ComplianceSettingMapper settingMapper;

    @Override
    public ComplianceSettingResponse getComplianceSetting(UUID organizationId) {
        return settingMapper.toResponse(findOrDefault(organizationId));
    }

    @Override
    public String getControlKeyPrefix(UUID organizationId) {
        return findOrDefault(organizationId).getControlKeyPrefix();
    }

    @Override
    public String getRiskKeyPrefix(UUID organizationId) {
        return findOrDefault(organizationId).getRiskKeyPrefix();
    }

    @Override
    public String getAssetKeyPrefix(UUID organizationId) {
        return findOrDefault(organizationId).getAssetKeyPrefix();
    }

    @Override
    public String getEvidenceKeyPrefix(UUID organizationId) {
        return findOrDefault(organizationId).getEvidenceKeyPrefix();
    }

    /**
     * The organization's settings row, or an unsaved row with the defaults when it
     * has none.
     */
    private ComplianceSetting findOrDefault(UUID organizationId) {
        Optional<ComplianceSetting> setting = settingRepository.findById(organizationId);
        if (setting.isPresent()) {
            return setting.get();
        }
        return ComplianceSetting.builder()
                .organizationId(organizationId)
                .build();
    }
}
