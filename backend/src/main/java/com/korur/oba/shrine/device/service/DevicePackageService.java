package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.dto.request.CompanyPortalPackageUpdateRequest;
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
 * @updated 2026-12-22
 */
public interface DevicePackageService {

    /**
     * Purpose:
     * Stores a package of the organization under the bundle identifier of its app, with the manifest the
     * Macs receive.
     *
     * Bigger picture:
     * A second save for the same app replaces the version, address, hash and size, so later installs send
     * the new file; Macs already sent the old one keep their row until they are sent the new one. A
     * caller saving one app from parallel requests serialises them itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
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
     * Queues InstallEnterpriseApplication of the package on a device of the organization unless the Mac was
     * already sent the package's current file under its ACTIVE enrollment or the enrollment it renews.
     *
     * Bigger picture:
     * Runs in its own transaction for the rollout, which lists the Macs before it queues them. It takes the
     * device-row lock before it looks at the Mac's row for the package, so two runs that listed the same Mac,
     * such as on two API pods, queue its file once: the second one waits for the lock and then skips.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param packageId      the device package ID
     * @return true when the install was queued, false when the Mac was already sent the current file
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no such device, DEV_NOT_006 when it has no such package
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    boolean installMissingPackage(UUID organizationId, UUID deviceId, UUID packageId);

    /**
     * Purpose:
     * Registers the Company Portal package of the organization, audited, which every enrolled Mac then
     * installs.
     *
     * Bigger picture:
     * Company Portal carries Microsoft's Platform SSO extension, so the Macs sign in with the organization's
     * Microsoft accounts. The package is stored under Company Portal's fixed bundle identifier and name; the
     * rollout queues it for every enrolled Mac not yet sent this file, including after a new file replaces an
     * older one. Parallel registrations of the organization run one after the other, so each audit row names
     * the file it replaced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param actor          the OWNER who registers the package
     * @param organizationId the organization whose Macs install it
     * @param request        the version, HTTPS address, SHA-256 and size of the package
     * @return the stored package
     */
    DevicePackageResponse saveCompanyPortal(User actor, UUID organizationId, CompanyPortalPackageUpdateRequest request);
}
