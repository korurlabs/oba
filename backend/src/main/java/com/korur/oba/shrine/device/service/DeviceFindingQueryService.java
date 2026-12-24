package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceFindingQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;

/**
 * Purpose:
 * Read side of the open Kazan findings of the organization's Macs, for the device page and the device list.
 *
 * Bigger picture:
 * A finding is a Kazan ticket opened for a device rule a Mac fails, open while the ticket is not DONE. Kazan is read
 * only through its finding query service, never its repositories.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface DeviceFindingQueryService {

    /**
     * Purpose:
     * Reads the open findings of one Mac of the organization.
     *
     * Bigger picture:
     * A device of another organization answers like a missing one, so its id reveals nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the compliance of the Mac, its findings oldest first
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    DeviceComplianceResponse getDeviceFindings(UUID organizationId, UUID deviceId);

    /**
     * Purpose:
     * Reads the open findings of a set of Macs of the organization, such as one page of the device list, in one
     * call to Kazan.
     *
     * Bigger picture:
     * An id of another organization or of a deleted Mac is left out rather than refused, so the answer reveals
     * nothing about it; the rows come in no set order and carry their device id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @param request        the device IDs
     * @return the compliance of each live Mac of the organization among the IDs
     */
    List<DeviceComplianceResponse> listDeviceFindings(UUID organizationId, DeviceFindingQueryRequest request);
}
