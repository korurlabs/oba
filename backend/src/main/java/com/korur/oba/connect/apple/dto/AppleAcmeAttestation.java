package com.korur.oba.connect.apple.dto;

/**
 * What a verified device attestation proves: the Mac's serial and UDID, the freshness value bound to
 * the challenge, and the hardware-bound key the certificate request must carry.
 *
 * @param serialNumber the attested serial number
 * @param udid         the attested UDID
 * @param freshness    the attested freshness value, the SHA-256 of the challenge token when fresh
 * @param keySha256    SHA-256 of the attested public key (SubjectPublicKeyInfo DER), lowercase hex
 */
public record AppleAcmeAttestation(String serialNumber, String udid, byte[] freshness, String keySha256) {

    /**
     * Purpose:
     * Names the attestation by its key hash only, so a log line never prints the device identifiers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the key hash
     */
    @Override
    public String toString() {
        return "AppleAcmeAttestation[keySha256=" + keySha256 + "]";
    }
}
