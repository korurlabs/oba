package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write side of the device baseline: an OWNER replaces the security settings every Mac of the organization is
 * held to. Reads live in {@link DeviceBaselineQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceBaselineServiceImpl
 */
public interface DeviceBaselineService {

    /**
     * Purpose:
     * Replaces the organization's device baseline as a whole.
     *
     * Bigger picture:
     * Runs in one transaction under the organization's baseline lock. A request that differs from the effective
     * baseline is stored in the organization's one row, writes one audit row with the old and new values and
     * emails every active OWNER through the outbox, all committed together. A request equal to the effective
     * baseline writes nothing, so an organization on the defaults keeps following them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param actor          the OWNER who changes the baseline
     * @param organizationId the organization whose Macs follow the baseline
     * @param request        the complete new baseline
     * @return the effective baseline after the request
     */
    DeviceBaselineResponse updateBaseline(User actor, UUID organizationId, DeviceBaselineUpdateRequest request);
}
