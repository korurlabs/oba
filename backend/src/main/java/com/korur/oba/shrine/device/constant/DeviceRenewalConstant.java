package com.korur.oba.shrine.device.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Purpose:
 * The daily run that watches Mac identity certificates: when it runs, how long before a certificate's end
 * it raises a ticket, the alert map system, the incident key and the ticket texts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceRenewalConstant {

    private DeviceRenewalConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Schedule ────────────────────────────────────────────────────────────
    // Early in the European working day (scheduler zone UTC), so a ticket is seen the day it opens.
    public static final String RUN_CRON = "${scheduling.ulak-device-renewal.cron:0 15 7 * * *}";

    // Renewal starts 30 days before the end, so a Mac that is off for two weeks still renews in time;
    // a certificate within 14 days of its end with no renewal under way needs a person.
    public static final Duration EXPIRY_ALERT_LEAD = Duration.ofDays(14);

    // ── Incident ────────────────────────────────────────────────────────────
    // The alert map system of every Ulak incident.
    public static final String INCIDENT_SYSTEM = "ulak";
    // One open ticket per Mac: the reporter opens nothing while a ticket with the same key is open.
    public static final String INCIDENT_KEY_PREFIX = "ulak-cert-expiry:";
    // Matches kaizen.tickets.incident_key. A serial may be 64 characters, so prefix plus serial can exceed it.
    public static final int INCIDENT_KEY_MAX_LENGTH = 64;
    public static final String TITLE_PREFIX = "Mac ";
    public static final String TITLE_ENDS_ON = ": management identity ends on ";
    public static final String DESCRIPTION_INTRO = "The management identity certificate of this Mac ends soon and no "
            + "renewal has completed. From then on the Admin app refuses the Mac's check-ins, and it can no longer be "
            + "locked, erased or given new settings.";
    public static final String LABEL_SERIAL = "Serial number: ";
    public static final String LABEL_ENDS_AT = "Certificate ends at: ";
    public static final String DESCRIPTION_ACTION = "Make sure the Mac is switched on and online, so it can renew its "
            + "identity. If it cannot come online before that date, re-enroll it.";
    public static final String LINE_BREAK = "\n";
    public static final String SECTION_BREAK = "\n\n";
}
