package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceSettingServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceSettingConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceSettingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceSettingRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceSettingService}: writes an organization's compliance
 * settings and hands out its control numbers.
 *
 * Bigger picture:
 * The counter is raised only by the atomic upsert of
 * {@link ComplianceSettingRepository#incrementAndGetControlKeyCounter}, and the
 * entity maps it read-only, so a prefix save never writes back a counter it read
 * before a concurrent create. The prefix is saved by the atomic upsert of
 * {@link ComplianceSettingRepository#upsertControlKeyPrefix}, so a first prefix
 * save and a first create of an organization cannot both insert its row. The old
 * prefix is read before the upsert only for the log line. The organization ADMIN
 * role for a prefix change is checked by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}) before
 * these methods run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceSettingServiceImpl implements ComplianceSettingService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceSettingServiceImpl.class);

    // Raises the counter and saves the prefix with atomic upserts.
    private final ComplianceSettingRepository settingRepository;

    // Maps the saved settings to the response.
    private final ComplianceSettingMapper settingMapper;

    // Records each issued number and prefix change for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Hands out the next control number of the organization, from 1.
     *
     * Bigger picture:
     * Runs with {@link Propagation#MANDATORY} inside the control create's transaction.
     * {@link ComplianceSettingRepository#incrementAndGetControlKeyCounter} creates the row
     * with the default prefix when it is missing and holds its row lock until the
     * transaction ends, so concurrent creates get distinct numbers and a failed create
     * rolls its number back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the new number
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int nextControlNumber(UUID organizationId) {
        int number = settingRepository.incrementAndGetControlKeyCounter(organizationId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_NUMBER_ISSUED, organizationId, number);

        return number;
    }

    /**
     * Sets the key prefix of new controls; existing controls keep their keys.
     *
     * Step 1 - Read the old prefix for the log:
     * The stored prefix, or {@link ComplianceSettingConstant#DEFAULT_CONTROL_KEY_PREFIX}
     * when the organization has no row, is read only so the log line shows the change.
     *
     * Step 2 - Save the new prefix:
     * {@link ComplianceSettingRepository#upsertControlKeyPrefix} inserts the row or
     * updates its prefix and last editor in one statement, so a first prefix save and a
     * first control create cannot both insert the row. The counter is not touched, so
     * the numbering goes on.
     *
     * Step 3 - Log and answer:
     * The change is logged, and the response is built from the saved prefix through
     * {@link ComplianceSettingMapper#toResponse}.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the authenticated user, recorded as the last editor
     * @param organizationId the organization of the request
     * @param request        the new prefix
     * @return the saved settings
     */
    @Override
    @Transactional
    public ComplianceSettingResponse updateComplianceSetting(User user, UUID organizationId,
            ComplianceSettingUpdateRequest request) {
        // 1. Read the old prefix for the log
        String oldPrefix = settingRepository.findControlKeyPrefixByOrganizationId(organizationId)
                .orElse(ComplianceSettingConstant.DEFAULT_CONTROL_KEY_PREFIX);

        // 2. Save the new prefix
        String savedPrefix = settingRepository.upsertControlKeyPrefix(organizationId, request.controlKeyPrefix(),
                user.getId());
        ComplianceSetting setting = ComplianceSetting.builder()
                .organizationId(organizationId)
                .controlKeyPrefix(savedPrefix)
                .build();

        // 3. Log and answer
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_KEY_PREFIX_CHANGED, organizationId, oldPrefix,
                savedPrefix);

        return settingMapper.toResponse(setting);
    }
}
