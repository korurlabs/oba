package com.korur.oba.shrine.device.service;

// 4. Internal
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;

/**
 * Purpose:
 * Emails the OWNERs and ADMINs of an organization that a credential of its Apple connection nears its end
 * or has ended, because an ended push certificate or server token silently cuts every Mac off.
 *
 * Bigger picture:
 * The daily check of the Apple connections reports each ending credential every day. A warning goes out
 * once per credential, end date and threshold (30 days, 7 days, ended): the warning row and the emails are
 * written in one transaction, so a restart, a second instance or a failed outbox write neither repeats nor
 * loses a warning.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.AppleCredentialWarningServiceImpl
 */
public interface AppleCredentialWarningService {

    /**
     * Purpose:
     * Emails the warning of the threshold the credential has reached, unless it was emailed before.
     *
     * @param event the ending credential
     */
    void warnAdmins(AppleCredentialEndingEvent event);
}
