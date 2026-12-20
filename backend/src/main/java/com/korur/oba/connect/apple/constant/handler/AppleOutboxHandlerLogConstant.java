package com.korur.oba.connect.apple.constant.handler;

/**
 * Log messages of the Apple outbox handler. They name the event by type and ids only.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleOutboxHandlerLogConstant {

    private AppleOutboxHandlerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String HANDLING = "Handling an Apple outbox event: eventId={}, type={}";
    public static final String HANDLED = "Handled an Apple outbox event: eventId={}, type={}";
}
