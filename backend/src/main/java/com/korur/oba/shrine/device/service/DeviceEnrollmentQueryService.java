package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Read side of the device enrollments, for other domains that must know whether an organization still
 * has Macs under management.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceEnrollmentQueryServiceImpl
 */
public interface DeviceEnrollmentQueryService {

    /**
     * Purpose:
     * Tells whether the organization has an enrollment that is PENDING, AUTHENTICATED or ACTIVE.
     *
     * Bigger picture:
     * Such an enrollment is a Mac that holds, or is about to use, an identity issued by the
     * organization's device CA and escrows its recovery key to the organization's escrow key. Only an
     * INACTIVE enrollment no longer needs either.
     *
     * @param organizationId the organization
     * @return true when at least one enrollment of the organization is not INACTIVE
     */
    boolean hasOpenEnrollment(UUID organizationId);
}
