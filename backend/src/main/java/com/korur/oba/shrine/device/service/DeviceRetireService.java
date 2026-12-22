package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceRetireRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Retires a Mac that leaves the company, such as the Mac of a leaver: Ulak stops managing it and it
 * leaves the organization's device list.
 *
 * Bigger picture:
 * Retiring queues the removal of the Ulak enrollment profile. macOS removes every profile Ulak installed
 * together with it, and then checks out, which ends the enrollment. The enrollment stays ACTIVE until then,
 * so the Mac can still fetch the removal. The owner link ends at once, because the person no longer uses
 * the Mac. Apple Business keeps the Mac assigned to the organization's MDM server, so a wiped Mac enrolls
 * again as a new device for its next user; releasing it from the organization is done in Apple Business. A
 * retirement counts against a budget per organization per hour apart from the lock and erase budget, so a
 * fleet retirement never blocks the lock of a lost Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceRetireServiceImpl
 */
public interface DeviceRetireService {

    /**
     * Purpose:
     * Queues the removal of the Mac's enrollment profile for an OWNER, ends the owner link and writes one
     * audit row in the same transaction.
     *
     * Bigger picture:
     * A refused request queues and audits nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param actor          the OWNER who asked
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the serial typed back and the reason
     * @return the queued removal
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException DEV_API_001 when the
     *         serial does not match
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment; DEV_STA_004 when the Mac is already being retired
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the
     *         organization's retirement budget for the hour is spent
     */
    DeviceActionResponse retire(User actor, UUID organizationId, UUID deviceId, DeviceRetireRequest request);
}
