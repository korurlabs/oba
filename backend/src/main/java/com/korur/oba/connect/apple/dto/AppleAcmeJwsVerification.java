package com.korur.oba.connect.apple.dto;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;

/**
 * The outcome of the JWS check of a signed ACME request: the caller, or why the request was refused.
 * Exactly one of the two is set.
 *
 * @param principal the verified caller, null when refused
 * @param refusal   the ACME error the request is refused with, null when verified
 */
public record AppleAcmeJwsVerification(UlakAcmePrincipal principal, AppleAcmeProblemType refusal) {
}
