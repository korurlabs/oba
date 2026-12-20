package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Read side of the device baseline, for other domains such as Kazan's device rules.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceBaselineQueryServiceImpl
 */
public interface DeviceBaselineQueryService {

    /**
     * Purpose:
     * Reads the organization's effective device baseline: the row it set, or the defaults when it has none.
     *
     * Bigger picture:
     * Reading never writes a row, so an organization that never set a baseline keeps following the defaults
     * when they change.
     *
     * @param organizationId the organization
     * @return the effective baseline
     */
    DeviceBaselineEntry getEffectiveBaseline(UUID organizationId);
}
