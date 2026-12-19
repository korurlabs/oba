package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceCommand;

/**
 * Purpose:
 * Read side of the device command queue. Every read is scoped to the organization, and a device of
 * another organization answers exactly like a missing one. Writes live in {@link DeviceCommandService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceCommandQueryServiceImpl
 */
public interface DeviceCommandQueryService {

    /**
     * Purpose:
     * Reads the command history of a device of the organization, newest first.
     *
     * Bigger picture:
     * The history spans every enrollment of the device, so the commands of a Mac before a wipe stay
     * visible. The entities carry the encrypted plists; a caller that builds a response leaves them out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @return the commands, newest first; empty when none was ever queued
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    List<DeviceCommand> getCommandHistory(UUID organizationId, UUID deviceId);
}
