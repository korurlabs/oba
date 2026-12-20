package com.korur.oba.shrine.device.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DevicePushTarget;
import com.korur.oba.shrine.device.dto.request.DeviceCommandQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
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

    /**
     * Purpose:
     * Lists one page of the command history of a device of the organization, across every enrollment.
     * A row carries no payload, result, PIN or ErrorChain, only whether the Mac reported an error.
     *
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param request        the paging and sort
     * @return the page of commands
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    Page<DeviceCommandResponse> listCommands(UUID organizationId, UUID deviceId, DeviceCommandQueryRequest request);

    /**
     * Purpose:
     * Reads what an MDM push to an enrollment of the organization needs.
     *
     * Bigger picture:
     * A push goes only to an ACTIVE enrollment that holds a push token and push magic: an ended
     * enrollment must not wake the Mac, and a Mac whose token Apple refused is reached again after its
     * next TokenUpdate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param enrollmentId   the enrollment to wake
     * @return the push target, empty when the enrollment is missing, not ACTIVE or has no token or magic
     */
    Optional<DevicePushTarget> findPushTarget(UUID organizationId, UUID enrollmentId);
}
