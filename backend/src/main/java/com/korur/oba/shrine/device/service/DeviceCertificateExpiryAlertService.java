package com.korur.oba.shrine.device.service;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;

/**
 * Purpose:
 * Raises the ticket for a Mac whose management identity ends soon with no renewal under way.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface DeviceCertificateExpiryAlertService {

    /**
     * Purpose:
     * Reports one ending enrollment as an incident ticket of the enrollment's organization.
     *
     * Bigger picture:
     * When the certificate ends, the Mac's check-ins are refused and it can no longer be locked or
     * erased, so a person must get it online to renew or re-enroll it. The incident key names the Mac's
     * serial, so the daily run opens one ticket per Mac however often it reports the same one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ending the ACTIVE enrollment whose certificate ends soon
     * @return CREATED when a ticket was opened, IGNORED when the Mac already has an open one
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_BOARD_FOUND when the
     *         organization has no board for Ulak incidents
     */
    IncidentOutcome reportEndingEnrollment(DeviceEnrollment ending);
}
