package com.korur.oba.connect.apple.enums;

// 2. Third-party
import org.bouncycastle.asn1.x509.KeyUsage;

/**
 * Purpose:
 * The roles of the key pairs Ulak generates for an Apple connection, with the algorithm, validity and key
 * usage of each.
 *
 * Bigger picture:
 * A pair serves one role only and its certificate says so in its key usage: the device CA only issues,
 * the profile signer only signs, the FileVault escrow and Apple Business keys only decrypt. A key stolen
 * from one role can then do nothing of another. Only the device CA is a CA, and with path length 0 it
 * can issue the Macs' certificates but no further CA.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum AppleConnectionKeyRole {

    // Issues the Macs' identity certificates; never installed as a trusted root on a Mac.
    DEVICE_CA("Ulak Device CA", "device CA", "EC", 0, "secp384r1", "SHA384withECDSA", 10,
            KeyUsage.keyCertSign | KeyUsage.cRLSign, true),

    // Signs the configuration profiles sent to the Macs.
    PROFILE_SIGNER("Ulak Profile Signing", "profile signer", "RSA", 3072, null, "SHA256withRSA", 5,
            KeyUsage.digitalSignature, false),

    // Decrypts the FileVault recovery keys the Macs encrypt to its certificate.
    FILEVAULT_ESCROW("Ulak FileVault Escrow", "FileVault escrow", "RSA", 3072, null, "SHA256withRSA", 10,
            KeyUsage.keyEncipherment, false),

    // Decrypts the Apple Business server token, which Apple encrypts to the certificate the admin uploads.
    ABM_TOKEN("Ulak Apple Business Token", "Apple Business token", "RSA", 2048, null, "SHA256withRSA", 5,
            KeyUsage.keyEncipherment, false);

    private final String commonName;
    private final String label;
    private final String keyAlgorithm;
    private final int keySize;
    private final String curveName;
    private final String signatureAlgorithm;
    private final int validityYears;
    private final int keyUsage;
    private final boolean certificateAuthority;

    AppleConnectionKeyRole(String commonName, String label, String keyAlgorithm, int keySize, String curveName,
                           String signatureAlgorithm, int validityYears, int keyUsage,
                           boolean certificateAuthority) {
        this.commonName = commonName;
        this.label = label;
        this.keyAlgorithm = keyAlgorithm;
        this.keySize = keySize;
        this.curveName = curveName;
        this.signatureAlgorithm = signatureAlgorithm;
        this.validityYears = validityYears;
        this.keyUsage = keyUsage;
        this.certificateAuthority = certificateAuthority;
    }

    /**
     * @return the common name of the certificate's subject
     */
    public String getCommonName() {
        return commonName;
    }

    /**
     * @return the name of the pair in log lines and refusals, never a value
     */
    public String getLabel() {
        return label;
    }

    /**
     * @return the JCA key algorithm, RSA or EC
     */
    public String getKeyAlgorithm() {
        return keyAlgorithm;
    }

    /**
     * @return the RSA modulus size in bits; 0 for an elliptic curve key, whose size the curve sets
     */
    public int getKeySize() {
        return keySize;
    }

    /**
     * @return the named curve of an elliptic curve key; null for an RSA key
     */
    public String getCurveName() {
        return curveName;
    }

    /**
     * @return the algorithm the certificate is self-signed with
     */
    public String getSignatureAlgorithm() {
        return signatureAlgorithm;
    }

    /**
     * @return the validity of the certificate in years
     */
    public int getValidityYears() {
        return validityYears;
    }

    /**
     * @return the key usage bits of the certificate
     */
    public int getKeyUsage() {
        return keyUsage;
    }

    /**
     * @return whether the certificate is a CA certificate
     */
    public boolean isCertificateAuthority() {
        return certificateAuthority;
    }
}
