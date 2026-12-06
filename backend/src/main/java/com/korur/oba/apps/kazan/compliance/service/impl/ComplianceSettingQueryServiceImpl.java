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
 * Purpose:
 * Implements {@link ComplianceSettingQueryService}: reads an organization's compliance
 * settings, such as the key prefix of new controls.
 *
 * Bigger picture:
 * All methods run within a read-only transaction, or join the caller's. An
 * organization without a settings row reads as an unsaved row, so the default
 * prefix lives in one place, the default of {@link ComplianceSetting}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceSettingQueryServiceImpl implements ComplianceSettingQueryService {

    // Reads the organization's settings row.
    private final ComplianceSettingRepository settingRepository;

    // Maps the settings to the response.
    private final ComplianceSettingMapper settingMapper;

    /**
     * Purpose:
     * Returns the compliance settings of the organization.
     *
     * Bigger picture:
     * Feeds the compliance settings screen and the CLI. The row, or its defaults, comes
     * from {@link #findOrDefault} and is mapped by {@link ComplianceSettingMapper#toResponse}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the settings, with the default prefix when the organization has saved none
     */
    @Override
    public ComplianceSettingResponse getComplianceSetting(UUID organizationId) {
        return settingMapper.toResponse(findOrDefault(organizationId));
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new controls of the organization.
     *
     * Bigger picture:
     * Read by {@link com.korur.oba.apps.kazan.compliance.service.ComplianceControlService#createControl}
     * after it took the control number, so a prefix change that committed first is used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getControlKeyPrefix(UUID organizationId) {
        return findOrDefault(organizationId).getControlKeyPrefix();
    }

    /**
     * Purpose:
     * Returns the organization's settings row, or an unsaved row with the defaults when
     * it has none.
     *
     * Bigger picture:
     * A read must never create data, so the default row is built in memory and not
     * saved; the defaults come from the builder of {@link ComplianceSetting}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the stored row, or an unsaved row with the defaults
     */
    private ComplianceSetting findOrDefault(UUID organizationId) {
        Optional<ComplianceSetting> setting = settingRepository.findById(organizationId);
        // The organization saved its settings once, so its own prefix is used.
        if (setting.isPresent()) {
            return setting.get();
        }
        return ComplianceSetting.builder()
                .organizationId(organizationId)
                .build();
    }
}
