package com.korur.oba.shrine.device.constant;

/**
 * The incidents Ulak raises on the organization's board through the alert route of its system.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceIncidentConstant {

    private DeviceIncidentConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // The alert map's system key of every Ulak incident.
    public static final String INCIDENT_SYSTEM = "ulak";

    // ── Refused push certificate ────────────────────────────────────────────
    // Keyed by connection, so repeated refusals join the one open ticket.
    public static final String APNS_CERTIFICATE_REJECTED_KEY_PREFIX = "ulak-apns-certificate-rejected:";
    public static final String APNS_CERTIFICATE_REJECTED_TITLE =
            "Apple refused the push certificate of the Apple connection";
    public static final String APNS_CERTIFICATE_REJECTED_DESCRIPTION = "Apple refused the push certificate of "
            + "Apple connection %s, so the Admin app cannot wake the organization's Macs: queued commands, a lock or an "
            + "erase among them, wait until a Mac checks in on its own. Renew the push certificate under "
            + "Integrations > Apple with the Apple Account that created it, then upload it.";
}
