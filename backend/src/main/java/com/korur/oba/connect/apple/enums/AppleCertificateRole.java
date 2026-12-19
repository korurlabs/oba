package com.korur.oba.connect.apple.enums;

// 2. Third-party
import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;

/**
 * The certificates Ulak holds with their private keys, each with the environment keys it is read from.
 *
 * Each role has its own key pair and never shares it with another: the device CA only issues device
 * certificates, the profile signer only signs profiles, the FileVault escrow key only decrypts escrowed
 * recovery keys, and the APNs identity only authenticates pushes to Apple.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Getter
@RequiredArgsConstructor
public enum AppleCertificateRole {

    DEVICE_CA(AppleConstant.ENV_DEVICE_CA_CERTIFICATE, AppleConstant.ENV_DEVICE_CA_KEY),
    PROFILE_SIGNING(AppleConstant.ENV_PROFILE_SIGNING_CERTIFICATE, AppleConstant.ENV_PROFILE_SIGNING_KEY),
    FILEVAULT_ESCROW(AppleConstant.ENV_FILEVAULT_ESCROW_CERTIFICATE, AppleConstant.ENV_FILEVAULT_ESCROW_KEY),
    APNS(AppleConstant.ENV_APNS_CERTIFICATE, AppleConstant.ENV_APNS_PRIVATE_KEY);

    private final String certificateEnvKey;
    private final String privateKeyEnvKey;
}
