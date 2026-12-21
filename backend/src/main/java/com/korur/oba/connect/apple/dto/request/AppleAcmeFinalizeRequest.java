package com.korur.oba.connect.apple.dto.request;

/**
 * The payload a Mac posts to finalize its order.
 *
 * @param csr the PKCS#10 certificate request, DER in base64url
 */
public record AppleAcmeFinalizeRequest(String csr) {
}
