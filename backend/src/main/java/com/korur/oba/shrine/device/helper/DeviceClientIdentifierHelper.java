package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceEnrollmentRequestConstant;
import com.korur.oba.shrine.device.constant.helper.DeviceClientIdentifierHelperLogConstant;

/**
 * Purpose:
 * Derives the ClientIdentifier of an enrollment request and the hash under which it is stored.
 *
 * Bigger picture:
 * Only the hash of a ClientIdentifier is stored, so a read of the database cannot replay a live value.
 * Yet a Mac that enrolls again while its request is live must get the same value back, so the value is
 * derived: a MAC under a key only the api holds, over the request's organization, serial and expiry.
 * The same row always gives the same value, and without the key the stored hash gives nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class DeviceClientIdentifierHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceClientIdentifierHelper.class);

    private final SecretKeySpec derivationKey;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds the derivation key from the platform secret once, at start.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param platformSecret the api's encryption secret
     * @param loggingService logs a derivation that cannot run
     */
    public DeviceClientIdentifierHelper(@Value("${encryption.secret}") String platformSecret,
            LoggingService loggingService) {
        this.loggingService = loggingService;
        byte[] secretBytes = platformSecret.getBytes(StandardCharsets.UTF_8);
        byte[] keyBytes = computeMac(new SecretKeySpec(secretBytes, DeviceEnrollmentRequestConstant.HMAC_ALGORITHM),
                DeviceEnrollmentRequestConstant.CLIENT_IDENTIFIER_KEY_LABEL);
        this.derivationKey = new SecretKeySpec(keyBytes, DeviceEnrollmentRequestConstant.HMAC_ALGORITHM);
    }

    /**
     * Purpose:
     * Derives the ClientIdentifier of a request from the values stored on its row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param serialNumber   the serial the request is bound to
     * @param expiresAt      the request's expiry, exactly as stored
     * @return the ClientIdentifier, base64url without padding
     * @throws InternalServerErrorException when the runtime offers no HMAC-SHA256
     */
    public String deriveClientIdentifier(UUID organizationId, String serialNumber, Instant expiresAt) {
        String input = organizationId + DeviceEnrollmentRequestConstant.DERIVATION_SEPARATOR + serialNumber
                + DeviceEnrollmentRequestConstant.DERIVATION_SEPARATOR + expiresAt.getEpochSecond()
                + DeviceEnrollmentRequestConstant.DERIVATION_SEPARATOR + expiresAt.getNano();
        byte[] mac = computeMac(derivationKey, input);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac);
    }

    /**
     * Purpose:
     * Hashes a ClientIdentifier the way the request row and the ACME order lookup store it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param clientIdentifier the ClientIdentifier
     * @return the SHA-256 of its UTF-8 bytes in lowercase hex
     */
    public String hashClientIdentifier(String clientIdentifier) {
        return DigestUtils.sha256Hex(clientIdentifier);
    }

    private byte[] computeMac(SecretKeySpec key, String input) {
        try {
            Mac mac = Mac.getInstance(DeviceEnrollmentRequestConstant.HMAC_ALGORITHM);
            mac.init(key);
            return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            // HmacSHA256 is required of every JDK, so this means a broken runtime; nothing can be enrolled.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                    DeviceClientIdentifierHelperLogConstant.DERIVATION_UNAVAILABLE, e, e.getClass().getSimpleName());
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
    }
}
