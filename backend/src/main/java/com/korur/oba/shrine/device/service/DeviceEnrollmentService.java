package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.IssuedEnrollment;

/**
 * Purpose:
 * Writes the enrollments of Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface DeviceEnrollmentService {

    /**
     * Purpose:
     * Binds a newly issued identity certificate to a PENDING enrollment of the Mac.
     *
     * Bigger picture:
     * The fingerprint is learned here, at issuance, never at Authenticate, so a certificate minted with
     * a stolen CA key alone has no enrollment and is refused. The Mac's device row is made on its first
     * enrollment and locked before the enrollment is written; every unused request of its serial is
     * closed in the same transaction. A renewal request carries the enrollment it renews onto the new
     * row. The caller holds the issuing connection's row lock, which serializes issuances of the
     * organization, so two first enrollments of one serial cannot both make a device row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param issued the issued certificate and the attested Mac
     * @return the id of the PENDING enrollment
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_002 when the request
     *         is gone, expired or was already used
     */
    UUID recordIssuance(IssuedEnrollment issued);

    /**
     * Purpose:
     * Hands out the ClientIdentifier a Mac enrolling through Setup Assistant puts in its ACME order.
     *
     * Bigger picture:
     * The value binds the coming ACME order to this organization and serial for a day. A Mac that enrolls
     * again while a first-enrollment request of its serial is live gets that same value back, so a
     * replayed enroll never cancels an enrollment in progress; every value of the serial ends only at
     * issuance. Only the hash of the value is stored. A renewal request is never handed out here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the Apple connection the Mac enrolls through
     * @param serialNumber   the Mac's serial number, as its signed device information gives it
     * @return the ClientIdentifier
     */
    String openEnrollmentRequest(UUID organizationId, String serialNumber);
}
