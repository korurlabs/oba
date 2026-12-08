package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceSettingServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceSettingQueryService}: the reads of an organization's compliance settings, the key
 * prefixes of new controls, risks, assets, evidence and policies.
 *
 * Bigger picture:
 * All methods run within a read-only transaction, or join the caller's. The prefixes come from the key sequences of the
 * organization through {@link KeySequenceQueryService#getPrefix}, which answers a kind's default prefix when the
 * organization never saved or used one, so the defaults live in one place.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceSettingQueryServiceImpl implements ComplianceSettingQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceSettingQueryServiceImpl.class);

    // Reads the prefix in force of each key kind.
    private final KeySequenceQueryService keySequenceQueryService;

    // Builds the settings response from the prefixes in force.
    private final ComplianceSettingMapper settingMapper;

    // Records each read, so a surprising prefix can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the compliance settings of the organization.
     *
     * Bigger picture:
     * Feeds the compliance settings screen and the CLI, which show the prefixes in force before any were saved. The
     * five prefixes are mapped by {@link ComplianceSettingMapper#toResponse}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the settings, with the default prefixes when the organization has saved none
     */
    @Override
    public ComplianceSettingResponse getComplianceSetting(UUID organizationId) {
        // Record which organization's settings are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_READING, organizationId);
        // Each prefix in force, the kind's default when the organization never saved one.
        String controlPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.CONTROL);
        String riskPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RISK);
        String assetPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.ASSET);
        String evidencePrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.EVIDENCE);
        String policyPrefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.POLICY);
        // Answer the prefixes in force.
        ComplianceSettingResponse settings = settingMapper.toResponse(controlPrefix, riskPrefix, assetPrefix,
                evidencePrefix, policyPrefix);
        // Record that the settings were read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SETTINGS_READ, organizationId);
        return settings;
    }
}
