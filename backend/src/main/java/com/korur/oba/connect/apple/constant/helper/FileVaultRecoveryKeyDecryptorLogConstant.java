package com.korur.oba.connect.apple.constant.helper;

/**
 * Purpose:
 * Log messages of opening an escrowed FileVault recovery key. They never name the key or its CMS.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class FileVaultRecoveryKeyDecryptorLogConstant {

    private FileVaultRecoveryKeyDecryptorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RECOVERY_KEY_DECRYPTING = "Decrypting an escrowed FileVault recovery key";
    public static final String RECOVERY_KEY_DECRYPTED = "Decrypted an escrowed FileVault recovery key";
    public static final String RECOVERY_KEY_CHECKING = "Checking a reported FileVault recovery key";
    public static final String RECOVERY_KEY_CHECKED = "Checked a reported FileVault recovery key: opens={}";
}
