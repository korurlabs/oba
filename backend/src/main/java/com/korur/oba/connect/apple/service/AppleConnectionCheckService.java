package com.korur.oba.connect.apple.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Checks exactly one Apple connection once a day: the ends of its credentials and one Apple Business
 * account call with its stored server token.
 *
 * Bigger picture:
 * Apple is called with the row read unlocked, and the result is stored afterwards in a short transaction
 * of its own ({@link AppleConnectionService#recordCheckResult}), so no row lock or database connection
 * waits on Apple. A credential that ends within the alert lead is published as an event, which the device
 * domain turns into a ticket on the organization's board.
 * A failure touches only this connection, which is why the daily run calls it once per connection.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.connect.apple.service.impl.AppleConnectionCheckServiceImpl
 */
public interface AppleConnectionCheckService {

    /**
     * Purpose:
     * Checks one connection, stores the result and publishes the credentials that end soon.
     *
     * Bigger picture:
     * Apple's refusal or silence is the result of the check, stored as the connection's error code. Any
     * other failure, such as a database error, goes up to the caller.
     *
     * @param connectionId ID of the connection
     */
    void checkConnection(UUID connectionId);
}
