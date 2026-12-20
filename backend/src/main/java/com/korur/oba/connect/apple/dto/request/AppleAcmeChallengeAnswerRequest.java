package com.korur.oba.connect.apple.dto.request;

/**
 * The payload a Mac posts to its device-attest-01 challenge.
 *
 * @param attObj the attestation object, CBOR in base64url
 */
public record AppleAcmeChallengeAnswerRequest(String attObj) {
}
