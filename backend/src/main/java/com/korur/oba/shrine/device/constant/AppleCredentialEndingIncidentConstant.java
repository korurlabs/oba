package com.korur.oba.shrine.device.constant;

/**
 * Alert map system, incident key and ticket texts of the ticket that a credential of an organization's
 * Apple connection ends.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialEndingIncidentConstant {

    private AppleCredentialEndingIncidentConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Alert map system key whose board receives the ticket; without a route, the default board does.
    public static final String INCIDENT_SYSTEM = "ulak";
    // Followed by the connection's ID and the credential's short name, so each credential of a connection
    // has one open ticket; the longest key has 59 of the 64 characters an incident key may have.
    public static final String INCIDENT_KEY_PREFIX = "apple-expiry-";
    public static final String INCIDENT_KEY_SEPARATOR = "-";
    public static final String TITLE_ENDS_ON = " ends on ";
    public static final String DESCRIPTION_INTRO = "A credential of the organization's Apple connection in the Admin "
            + "app ends soon or has ended. ";
    public static final String LABEL_CREDENTIAL = "Credential: ";
    public static final String LABEL_CONNECTION = "Connection: ";
    public static final String LABEL_ENDS_AT = "Ends at: ";
    public static final String LINE_BREAK = "\n";
    public static final String SECTION_BREAK = "\n\n";
}
