package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;

/**
 * Purpose:
 * Write side of the device command queue: the one way other features queue an MDM command for a Mac.
 * Queueing stores the command and an outbox event that pushes the Mac once the transaction commits; the
 * Mac then fetches its commands when it checks in. Reads live in {@link DeviceCommandQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceCommandServiceImpl
 */
public interface DeviceCommandService {

    /**
     * Purpose:
     * Queues a command for the ACTIVE enrollment of a device of the organization and asks for a push to it.
     *
     * Bigger picture:
     * Takes the device-row lock before it reads the enrollment, so a command is never queued for an
     * enrollment a parallel change is ending, and joins the caller's transaction, so a feature that
     * queues several commands stores all or none. The push is an outbox event of the same transaction, so
     * it leaves only for a committed command. The payload is stored encrypted and never logged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param requestType    the kind of command
     * @param payloadPlist   the Command dictionary (RequestType and its fields) as an XML property list, in
     *                       clear; the CommandUUID is added when the Mac fetches it
     * @return the stored QUEUED command, with the CommandUUID the Mac will answer with
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand enqueue(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist);

    /**
     * Purpose:
     * Queues a command that acts on no profile, with who asked, for the ACTIVE enrollment of a device of the
     * organization and asks for a push to it.
     *
     * Bigger picture:
     * Same lock, transaction and push as {@link #enqueue(UUID, UUID, DeviceCommandRequestType, String)}.
     * The requester is set before the first save, since it can never change once the command is stored, so
     * the command history tells whether a person or Ulak itself asked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId    the organization that manages the Mac
     * @param deviceId          the device ID
     * @param requestType       the kind of command; not a profile command, which names its profile
     * @param payloadPlist      the Command dictionary as an XML property list, in clear
     * @param requestedByUserId the user who asked, or null when Ulak queues the command on its own
     * @return the stored QUEUED command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand enqueueRequested(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist, UUID requestedByUserId);

    /**
     * Purpose:
     * Queues an OWNER's lock or erase for the ACTIVE enrollment of a device of the organization and asks
     * for a push to it.
     *
     * Bigger picture:
     * Same lock, transaction and push as {@link #enqueue(UUID, UUID, DeviceCommandRequestType, String)}.
     * The command also records who asked, the PIN in its own encrypted column and never in the payload,
     * so it can be revealed later and is joined to the command only at delivery, and the deadline after which a Mac that never ran it is
     * reported. The caller has taken the destructive-action lock before this call takes the device-row
     * lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId    the organization that manages the Mac
     * @param deviceId          the device ID
     * @param requestType       DEVICE_LOCK or ERASE_DEVICE
     * @param payloadPlist      the Command dictionary as an XML property list, in clear, without the PIN
     * @param lockPin           the PIN the Mac receives with the command, in clear; never logged
     * @param requestedByUserId the OWNER who asked
     * @param deadlineAt        when the command is reported as overdue if the Mac has not run it
     * @return the stored QUEUED command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand enqueueDeviceAction(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist, String lockPin, UUID requestedByUserId, Instant deadlineAt);

    /**
     * Purpose:
     * Queues an InstallProfile or RemoveProfile for the ACTIVE enrollment of a device of the organization,
     * naming the profile it acts on, and asks for a push to it.
     *
     * Bigger picture:
     * Same lock, transaction and push as {@link #enqueue(UUID, UUID, DeviceCommandRequestType, String)}.
     * The profile identifier is stored on the command, so the command history tells which profile it was.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId    the organization that manages the Mac
     * @param deviceId          the device ID
     * @param requestType       INSTALL_PROFILE or REMOVE_PROFILE
     * @param payloadPlist      the Command dictionary as an XML property list, in clear
     * @param profileIdentifier the PayloadIdentifier of the profile the command acts on
     * @return the stored QUEUED command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand enqueueProfileCommand(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist, String profileIdentifier);

    /**
     * Purpose:
     * Queues a command an OWNER's request caused, like
     * {@link #enqueue(UUID, UUID, DeviceCommandRequestType, String)}, with who asked set before the first
     * save, since the requester can never change once the command is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId    the organization that manages the Mac
     * @param deviceId          the device ID
     * @param requestType       the kind of command
     * @param payloadPlist      the Command dictionary as an XML property list, in clear
     * @param requestedByUserId the OWNER whose request caused the command
     * @return the stored QUEUED command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    DeviceCommand enqueueRequestedCommand(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist, UUID requestedByUserId);

    /**
     * Purpose:
     * Queues an OWNER's profile command like {@link #enqueueProfileCommand}, with who asked and its deadline,
     * both set before the first save, since the requester can never change once the command is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId    the organization that manages the Mac
     * @param deviceId          the device ID
     * @param requestType       INSTALL_PROFILE or REMOVE_PROFILE
     * @param payloadPlist      the Command dictionary as an XML property list, in clear
     * @param profileIdentifier the PayloadIdentifier of the profile the command acts on
     * @param requestedByUserId the OWNER who asked
     * @param deadlineAt        when the command is reported as overdue if the Mac has not run it
     * @return the stored QUEUED command
     */
    DeviceCommand enqueueRequestedProfileCommand(UUID organizationId, UUID deviceId,
            DeviceCommandRequestType requestType, String payloadPlist, String profileIdentifier,
            UUID requestedByUserId, Instant deadlineAt);

    /**
     * Purpose:
     * Forgets the push token Apple refused for an enrollment of the organization.
     *
     * Bigger picture:
     * Apple refuses a token the Mac no longer uses; pushing it again only fails. The Mac sends a new
     * token in its next TokenUpdate, and a token stored since the refused push is kept.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param enrollmentId   the enrollment whose token Apple refused
     * @param rejectedToken  the token Apple refused
     * @return true when the token was cleared, false when the enrollment already holds another one
     */
    boolean clearRejectedPushToken(UUID organizationId, UUID enrollmentId, String rejectedToken);
}
