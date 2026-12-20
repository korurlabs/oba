package com.korur.oba.connect.apple.apns.enums;

/**
 * What became of one MDM push, as far as the sender must act on it.
 */
public enum ApnsPushOutcome {

    // Apple took the push; the Mac checks in when it receives it.
    DELIVERED,
    // Apple will never deliver to this token; the Mac sends a new one in its next TokenUpdate.
    TOKEN_REJECTED,
    // Apple refuses the push certificate, or it expired: no Mac of the connection can be woken until an
    // admin renews it.
    CERTIFICATE_REJECTED,
    // Apple refused this push for another reason, which a retry does not change.
    REFUSED,
    // Apple could not be reached or stayed busy through every attempt; a later retry may succeed.
    UNAVAILABLE
}
