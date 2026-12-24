package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * The check-in messages a managed Mac sends that Ulak acts on.
 *
 * Bigger picture:
 * Each value carries the MessageType string the Mac writes, so the plist reader maps a body to a
 * value without a second table. A message type that is not listed is refused before it reaches the
 * device domain. Not stored in the database.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
public enum DeviceCheckInMessageType implements DeviceMessageKind {

    // The Mac presents its serial number and UDID before it sends its push token.
    AUTHENTICATE("Authenticate"),

    // The Mac sends or renews the push token, push magic and topic Ulak reaches it with.
    TOKEN_UPDATE("TokenUpdate"),

    // The Mac reports that its management profile was removed.
    CHECK_OUT("CheckOut"),

    // The Mac asks for its declarative management tokens or declaration list.
    DECLARATIVE_MANAGEMENT("DeclarativeManagement"),

    // A user of the Mac asks to authenticate a user channel, which Ulak does not serve.
    USER_AUTHENTICATE("UserAuthenticate");

    private final String messageType;

    DeviceCheckInMessageType(String messageType) {
        this.messageType = messageType;
    }

    /**
     * Purpose:
     * Returns the MessageType string the Mac writes for this message.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @return the MessageType value
     */
    public String getMessageType() {
        return messageType;
    }
}
