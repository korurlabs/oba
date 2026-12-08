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
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceSettingServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceSettingQueryService}: the reads of an organization's compliance settings, the key
 * prefixes of new controls, risks, assets and evidence.
 *
 * Bigger picture:
 * All methods run within a read-only transaction, or join the caller's. An organization without a settings row reads as
 * an unsaved row, so the default prefixes live in one place, the defaults of {@link ComplianceSetting}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceSettingQueryServiceImpl implements ComplianceSettingQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceSettingQueryServiceImpl.class);

    // Reads the settings row of an organization by its ID.
    private final ComplianceSettingRepository settingRepository;

    // Builds the settings response from a saved or default row.
    private final ComplianceSettingMapper settingMapper;

    // Records each read, so a surprising prefix can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the compliance settings of the organization.
     *
     * Bigger picture:
     * Feeds the compliance settings screen and the CLI, which show the prefixes in force before any were saved. The
     * row, or its defaults, comes from {@link #findOrDefault} and is mapped by {@link ComplianceSettingMapper#toResponse}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the settings, with the default prefixes when the organization has saved none
     */
    @Override
    public ComplianceSettingResponse getComplianceSetting(UUID organizationId) {
        // Record which organization's settings are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_READING, organizationId);
        // An organization that never saved its settings sees the defaults.
        ComplianceSetting settingsInForce = findOrDefault(organizationId);
        // Answer the prefixes in force.
        ComplianceSettingResponse settings = settingMapper.toResponse(settingsInForce);
        // Record that the settings were read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_READ, organizationId);
        return settings;
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new controls of the organization.
     *
     * Bigger picture:
     * Read by {@link com.korur.oba.apps.kazan.compliance.service.ComplianceControlService#createControl} after it took
     * the control number, inside the same transaction, so a prefix change that committed first is used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getControlKeyPrefix(UUID organizationId) {
        // Record which organization's control key prefix is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_KEY_PREFIX_READING, organizationId);
        // The saved prefix, or the default when the organization never saved one.
        String controlKeyPrefix = findOrDefault(organizationId).getControlKeyPrefix();
        // Record the prefix the next control key will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CONTROL_KEY_PREFIX_READ, organizationId, controlKeyPrefix);
        return controlKeyPrefix;
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new risks of the organization.
     *
     * Bigger picture:
     * Read by the risk create, which joins the prefix and the next number into the key inside the same transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getRiskKeyPrefix(UUID organizationId) {
        // Record which organization's risk key prefix is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_KEY_PREFIX_READING, organizationId);
        // The saved prefix, or the default when the organization never saved one.
        String riskKeyPrefix = findOrDefault(organizationId).getRiskKeyPrefix();
        // Record the prefix the next risk key will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RISK_KEY_PREFIX_READ, organizationId, riskKeyPrefix);
        return riskKeyPrefix;
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new assets of the organization.
     *
     * Bigger picture:
     * Read by the asset create, which joins the prefix and the next number into the key inside the same transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getAssetKeyPrefix(UUID organizationId) {
        // Record which organization's asset key prefix is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_PREFIX_READING, organizationId);
        // The saved prefix, or the default when the organization never saved one.
        String assetKeyPrefix = findOrDefault(organizationId).getAssetKeyPrefix();
        // Record the prefix the next asset key will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ASSET_KEY_PREFIX_READ, organizationId, assetKeyPrefix);
        return assetKeyPrefix;
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new evidence of the organization.
     *
     * Bigger picture:
     * Read by the evidence create, which joins the prefix and the next number into the key inside the same transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getEvidenceKeyPrefix(UUID organizationId) {
        // Record which organization's evidence key prefix is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_KEY_PREFIX_READING, organizationId);
        // The saved prefix, or the default when the organization never saved one.
        String evidenceKeyPrefix = findOrDefault(organizationId).getEvidenceKeyPrefix();
        // Record the prefix the next evidence key will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, EVIDENCE_KEY_PREFIX_READ, organizationId, evidenceKeyPrefix);
        return evidenceKeyPrefix;
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new playbooks of the organization.
     *
     * Bigger picture:
     * Read by the playbook create, which joins the prefix and the next number into the key inside the same
     * transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getPlaybookKeyPrefix(UUID organizationId) {
        // Record which organization's playbook key prefix is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEY_PREFIX_READING, organizationId);
        // The saved prefix, or the default when the organization never saved one.
        String playbookKeyPrefix = findOrDefault(organizationId).getPlaybookKeyPrefix();
        // Record the prefix the next playbook key will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PLAYBOOK_KEY_PREFIX_READ, organizationId, playbookKeyPrefix);
        return playbookKeyPrefix;
    }

    /**
     * Purpose:
     * Returns the key prefix in force for new drills of the organization.
     *
     * Bigger picture:
     * Read by the drill create, which joins the prefix and the next number into the key inside the same
     * transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the prefix, the default one when the organization has no settings row
     */
    @Override
    public String getDrillKeyPrefix(UUID organizationId) {
        // Record which organization's drill key prefix is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_KEY_PREFIX_READING, organizationId);
        // The saved prefix, or the default when the organization never saved one.
        String drillKeyPrefix = findOrDefault(organizationId).getDrillKeyPrefix();
        // Record the prefix the next drill key will use.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DRILL_KEY_PREFIX_READ, organizationId, drillKeyPrefix);
        return drillKeyPrefix;
    }

    /**
     * Purpose:
     * Reads the organization's settings row, or builds an unsaved row with the defaults when it has none.
     *
     * Bigger picture:
     * Shared by every read of this service, so a missing row never needs a write and the defaults come only from the
     * entity.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @return the saved row, or an unsaved row with the default prefixes
     */
    private ComplianceSetting findOrDefault(UUID organizationId) {
        Optional<ComplianceSetting> setting = settingRepository.findById(organizationId);
        // The organization saved its settings once, so its own prefix is used.
        if (setting.isPresent()) {
            return setting.get();
        }
        // An organization that never saved its settings has no row, so the defaults of a new row apply.
        return ComplianceSetting.builder()
                .organizationId(organizationId)
                .build();
    }
}
