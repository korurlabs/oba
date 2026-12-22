package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;

/**
 * Purpose:
 * Read side of the login profiles of the Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceLoginProfileQueryServiceImpl
 */
public interface DeviceLoginProfileQueryService {

    /**
     * Purpose:
     * Lists, across every organization with login settings, the Macs that still need a login profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param limit the most Macs to return
     * @return the Macs; empty when every Mac has what it needs
     */
    List<DeviceLoginProfileTargetProjection> listMacsMissingLoginProfile(int limit);
}
