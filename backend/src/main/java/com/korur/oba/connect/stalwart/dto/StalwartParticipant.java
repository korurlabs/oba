package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Someone who takes part in an event.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param name                the name, or null
 * @param calendarAddress     the address with "mailto:" before it, or null
 * @param participationStatus needs-action, accepted, declined or tentative; or null
 * @param sendTo              where answers go, by method; an older way to give the address, or null
 * @param roles               the roles in the event; the organizer has the role owner
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StalwartParticipant(String name, String calendarAddress, String participationStatus,
                                  Map<String, String> sendTo, Map<String, Boolean> roles) {

    private static final String MAIL_SCHEME = "mailto:";
    private static final String BY_MAIL = "imip";

    public StalwartParticipant {
        // The server leaves out what is empty
        if (sendTo == null) {
            sendTo = Map.of();
        }
        if (roles == null) {
            roles = Map.of();
        }
    }

    /**
     * Returns the mail address of the participant.
     *
     * @return the address without the scheme before it; empty when none is known
     */
    public String address() {
        // The newer field wins; older programs only fill the other one
        String address = Objects.requireNonNullElse(calendarAddress, sendTo.getOrDefault(BY_MAIL, ""));
        // Oba compares plain addresses
        return removeScheme(address);
    }

    private String removeScheme(String address) {
        // Some programs write it in capitals
        if (address.toLowerCase(Locale.ROOT).startsWith(MAIL_SCHEME)) {
            return address.substring(MAIL_SCHEME.length());
        }
        return address;
    }
}
