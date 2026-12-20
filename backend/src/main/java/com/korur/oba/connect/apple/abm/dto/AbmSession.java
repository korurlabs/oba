package com.korur.oba.connect.apple.abm.dto;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

/**
 * An open session with Apple's device enrollment service: the server token it was opened with and
 * the session value Apple gave. The ABM client renews the value when Apple rejects it and takes a new
 * one when Apple hands one out with an answer, so one caller uses it for a series of calls. It is not
 * shared between threads. Its text form shows no value.
 */
@Getter
public final class AbmSession {

    private final AbmServerToken serverToken;
    @Setter
    private String sessionToken;

    public AbmSession(AbmServerToken serverToken, String sessionToken) {
        this.serverToken = serverToken;
        this.sessionToken = sessionToken;
    }

    @Override
    public String toString() {
        return "AbmSession[accessTokenExpiry=" + serverToken.accessTokenExpiry() + "]";
    }
}
