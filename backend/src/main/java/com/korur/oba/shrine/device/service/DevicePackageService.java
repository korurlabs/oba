package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.dto.request.DevicePackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores the installer packages of the organization's Macs and installs them with
 * InstallEnterpriseApplication.
 *
 * Bigger picture:
 * A package is stored once per app with its manifest, pinned by SHA-256 and size, and stays at its
 * vendor's HTTPS address. The Mac's answer to an install is recorded on the command row by the connect
 * endpoint, and the device's package row names that command.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public interface DevicePackageService {

    /**
     * Purpose:
     * Stores a package of the organization under the bundle identifier of its app, with the manifest the
     * Macs receive.
     *
     * Bigger picture:
     * A second save for the same app replaces the version, address, hash and size, so later installs send
     * the new file, and the app counts as required; Macs already sent the old one keep their row until they
     * are sent the new one. A caller saving one app from parallel requests serialises them itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs receive the package
     * @param definition     the app, the HTTPS address, the SHA-256 and the size of the package
     * @return the stored package
     */
    DevicePackage savePackage(UUID organizationId, DevicePackageDefinition definition);

    /**
     * Purpose:
     * Queues InstallEnterpriseApplication of the package on a device of the organization.
     *
     * Bigger picture:
     * Joins the caller's transaction. The command carries the manifest stored with the package, so the Mac
     * downloads the package itself and installs it only when its SHA-256 matches. The device's row for the package then
     * names this command and the hash it sends.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param packageId      the device package ID
     * @return the queued command
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_006 when the
     *         organization has no such package, DEV_NOT_001 when it has no such device
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException DEV_INT_001
     *         when the stored manifest is not a readable property list dictionary
     */
    DeviceCommand installPackage(UUID organizationId, UUID deviceId, UUID packageId);

    /**
     * Purpose:
     * Queues InstallEnterpriseApplication of a required app on a device of the organization unless the Mac
     * no longer misses it.
     *
     * Bigger picture:
     * Runs in its own transaction for the rollout, which lists the Macs before it queues them. It takes the
     * device-row lock before it checks the Mac again, so two runs that listed the same Mac, such as on two
     * API pods, queue one file once: the second one waits for the lock and then skips.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param packageId      the device package ID
     * @param retryBefore    the cutoff of the run that listed the Mac, so this check agrees with the list
     * @return true when the install was queued, false when the Mac needs nothing
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no such device
     */
    boolean installMissingRequiredApp(UUID organizationId, UUID deviceId, UUID packageId, Instant retryBefore);

    /**
     * Purpose:
     * Registers an app every Mac of the organization must have: stores its package and audits the change.
     * The rollout then sends the file to each enrolled Mac whose app list does not already show the app landed,
     * in the registered version or a newer numeric one.
     *
     * Bigger picture:
     * The bundle identifier names the app, so a second registration replaces the file, and one after the app
     * stopped being required makes it required again. Parallel registrations of one app run one after the
     * other, so each audit row names the file it replaced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param actor          the OWNER who registers the app
     * @param organizationId the organization whose Macs install it
     * @param request        the app and the HTTPS address, SHA-256 and size of its package
     * @return the stored package
     */
    DevicePackageResponse registerRequiredApp(User actor, UUID organizationId, DevicePackageUpdateRequest request);

    /**
     * Purpose:
     * Stops requiring an app on the organization's Macs, audited.
     *
     * Bigger picture:
     * No further Mac is sent the package. The app stays on the Macs that have it, and an install already
     * queued for a Mac still runs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param actor          the OWNER who stops requiring the app
     * @param organizationId the organization of the request
     * @param packageId      the device package ID
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_006 when the
     *         organization requires no app with the ID
     */
    void stopRequiringApp(User actor, UUID organizationId, UUID packageId);
}
