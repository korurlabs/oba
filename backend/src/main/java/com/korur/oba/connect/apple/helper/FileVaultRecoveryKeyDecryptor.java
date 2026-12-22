package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.bouncycastle.cms.CMSEnvelopedData;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.RecipientInformation;
import org.bouncycastle.cms.jcajce.JceKeyTransEnvelopedRecipient;
import org.bouncycastle.cms.jcajce.JceKeyTransRecipientId;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.connect.apple.constant.FileVaultEscrowConstant;
import com.korur.oba.connect.apple.constant.helper.FileVaultRecoveryKeyDecryptorLogConstant;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Opens the FileVault recovery key a Mac escrowed: the CMS EnvelopedData the Mac encrypted to the
 * organization's escrow certificate.
 *
 * Bigger picture:
 * The Mac sends the key as the base64 of the envelope; inside is a property list with the key, or on
 * some macOS versions the key alone. A stored envelope that does not open is a server fault, never the
 * caller's, so it answers 500. Neither the envelope nor the key reaches a log line.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class FileVaultRecoveryKeyDecryptor {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FileVaultRecoveryKeyDecryptor.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    private final AppleCredentialValidator appleCredentialValidator;
    private final LoggingService loggingService;

    /**
     * Opens an escrowed recovery key with the connection's escrow pair.
     *
     * @param escrowedEnvelope  the base64 CMS the Mac sent, as stored
     * @param escrowCertificate the connection's FileVault escrow certificate
     * @param escrowPrivateKey  the connection's FileVault escrow private key
     * @return the recovery key the user types to unlock the Mac
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         {@link ExceptionDomainAppleError#INT_APPLE_STORED_CREDENTIAL_UNREADABLE} when the envelope does
     *         not open with the pair or holds no key
     */
    public String decrypt(String escrowedEnvelope, X509Certificate escrowCertificate, PrivateKey escrowPrivateKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                FileVaultRecoveryKeyDecryptorLogConstant.RECOVERY_KEY_DECRYPTING);
        // Open the envelope with the escrow key; an envelope made for another certificate does not open.
        byte[] openedEnvelope = findOpenedEnvelope(escrowedEnvelope, escrowCertificate, escrowPrivateKey);
        appleCredentialValidator.ensureCredentialRead(openedEnvelope, AppleCredentialSource.STORED,
                FileVaultEscrowConstant.RECOVERY_KEY_LABEL, ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
        // Take the key out of the property list, or the opened text itself when it is the key alone.
        String recoveryKey = findRecoveryKey(openedEnvelope);
        appleCredentialValidator.ensureCredentialRead(recoveryKey, AppleCredentialSource.STORED,
                FileVaultEscrowConstant.RECOVERY_KEY_LABEL, ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                FileVaultRecoveryKeyDecryptorLogConstant.RECOVERY_KEY_DECRYPTED);
        return recoveryKey;
    }

    /**
     * Purpose:
     * Answers whether an envelope a Mac reported opens with the connection's escrow pair and holds a
     * recovery key in the form a reveal shows.
     *
     * Bigger picture:
     * A Mac's report comes from outside, so a failure here is an answer, not a server fault. A key accepted
     * here must be one a reveal accepts too, so it is held to the same recovery key format. The opened key
     * is dropped at once; neither the envelope nor the key reaches a log line.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param reportedEnvelope  the base64 CMS the Mac reported
     * @param escrowCertificate the connection's FileVault escrow certificate
     * @param escrowPrivateKey  the connection's FileVault escrow private key
     * @return true when the envelope opens and holds a well-formed recovery key
     */
    public boolean opens(String reportedEnvelope, X509Certificate escrowCertificate, PrivateKey escrowPrivateKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                FileVaultRecoveryKeyDecryptorLogConstant.RECOVERY_KEY_CHECKING);
        // Open the envelope with the escrow key; an envelope made for another certificate does not open.
        byte[] openedEnvelope = findOpenedEnvelope(reportedEnvelope, escrowCertificate, escrowPrivateKey);
        // Take the key out of the property list, or the opened text itself when it is the key alone.
        String recoveryKey = findRecoveryKey(openedEnvelope);
        // Only a key in the form the user types at the Mac can ever be revealed.
        boolean opens = isWellFormedRecoveryKey(recoveryKey);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                FileVaultRecoveryKeyDecryptorLogConstant.RECOVERY_KEY_CHECKED, opens);
        return opens;
    }

    private byte[] findOpenedEnvelope(String escrowedEnvelope, X509Certificate escrowCertificate,
            PrivateKey escrowPrivateKey) {
        try {
            byte[] envelope = Base64.getDecoder()
                    .decode(FileVaultEscrowConstant.WHITESPACE.matcher(escrowedEnvelope).replaceAll(""));
            CMSEnvelopedData envelopedData = new CMSEnvelopedData(envelope);
            // Only the recipient entry of this connection's certificate can be opened with its key.
            RecipientInformation recipient = envelopedData.getRecipientInfos()
                    .get(new JceKeyTransRecipientId(escrowCertificate));
            if (recipient == null) {
                return null;
            }
            return recipient.getContent(new JceKeyTransEnvelopedRecipient(escrowPrivateKey)
                    .setProvider(BOUNCY_CASTLE));
        } catch (CMSException | RuntimeException exception) {
            // rule-10-no-op -- reason: null is the answer to both callers: decrypt hands it to the
            // validator, which answers 500 and logs the failure, and opens answers false, which makes
            // its caller log a warning and refuse the key. The parser's message may quote the
            // envelope, so it is not kept.
            return null;
        }
    }

    private String findRecoveryKey(byte[] openedEnvelope) {
        // An envelope that did not open holds no key.
        if (openedEnvelope == null) {
            return null;
        }
        String text = new String(openedEnvelope, StandardCharsets.UTF_8).strip();
        if (!text.contains(FileVaultEscrowConstant.PLIST_MARKER)) {
            if (text.isEmpty()) {
                return null;
            }
            return text;
        }
        Matcher recoveryKey = FileVaultEscrowConstant.RECOVERY_KEY_IN_PLIST.matcher(text);
        if (!recoveryKey.find()) {
            return null;
        }
        return recoveryKey.group(1).strip();
    }

    private boolean isWellFormedRecoveryKey(String recoveryKey) {
        // No key at all, or a key in another form, is one a reveal would refuse.
        if (recoveryKey == null) {
            return false;
        }
        return FileVaultEscrowConstant.RECOVERY_KEY_FORMAT.matcher(recoveryKey).matches();
    }
}
