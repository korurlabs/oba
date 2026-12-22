package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceEraseRequest;
import com.korur.oba.shrine.device.dto.request.DeviceLockRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Locks or erases a lost Mac on behalf of an organization OWNER.
 *
 * Bigger picture:
 * Both are destructive and cannot be recalled once the Mac runs them, so each requires the Mac's serial
 * typed back, counts against a budget of locks and erases per organization per hour, and writes one audit
 * row in the same transaction as the queued command. A refused request queues and records nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.device.service.impl.DeviceActionServiceImpl
 */
public interface DeviceActionService {

    /**
     * Queues a DeviceLock with a server-generated PIN and the OWNER's message.
     *
     * @param actor          the OWNER who asked
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the serial typed back, the reason and the optional message
     * @return the queued command, without the PIN
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException DEV_API_001 when the
     *         serial does not match
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the
     *         organization's lock and erase budget for the hour is spent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceActionResponse lock(User actor, UUID organizationId, UUID deviceId, DeviceLockRequest request);

    /**
     * Queues an EraseDevice.
     *
     * @param actor          the OWNER who asked
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the serial typed back and the reason
     * @return the queued command, without the PIN
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException DEV_API_001 when the
     *         serial does not match
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the
     *         organization's lock and erase budget for the hour is spent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceActionResponse erase(User actor, UUID organizationId, UUID deviceId, DeviceEraseRequest request);
}
