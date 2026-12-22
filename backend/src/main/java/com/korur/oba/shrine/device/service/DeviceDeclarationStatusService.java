package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Stores the declaration statuses a managed Mac reports through the status endpoint of declarative device
 * management.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceDeclarationStatusServiceImpl
 */
public interface DeviceDeclarationStatusService {

    /**
     * Purpose:
     * Stores what a Mac reports about its organization's declarations, one row per device and declaration,
     * and its macOS update state.
     *
     * Bigger picture:
     * A Mac reports its declarations as one whole status item, so a report that carries it replaces every
     * stored status of the device, and a report without it leaves them as they are. A status of a
     * declaration the organization does not have, or with a server token Ulak never hands out, is left out,
     * because a Mac is sent no such declaration. The macOS update state and version the report carries are
     * stored as the device's SOFTWARE_UPDATE inventory; a report without them leaves it as it is. The caller holds the device-row lock and passes the
     * organization and device of the verified signer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the verified signer
     * @param deviceId       the device of the verified signer
     * @param statusReport   the JSON status report the Mac sent
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException DEV_API_002 when the report
     *         is not JSON
     */
    void saveStatusReport(UUID organizationId, UUID deviceId, String statusReport);
}
