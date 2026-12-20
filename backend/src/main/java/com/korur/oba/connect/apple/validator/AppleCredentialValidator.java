package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.constant.validator.AppleCredentialValidatorLogConstant;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refuses an Apple credential that could not be read or used. An uploaded value is the administrator's
 * mistake and is answered with 400; a stored or generated value read before is a server fault and is
 * answered with 500; a configured value stops startup, with a message that names the environment key the
 * caller passes as the label. The log line names the credential by the caller's label, never its value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleCredentialValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleCredentialValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures a credential was read from its value.
     *
     * @param credential  what was read, or null when the value held nothing usable
     * @param source      where the value comes from
     * @param label       what was being read, such as "APNs certificate"
     * @param uploadError the code that tells an administrator what was wrong with an upload
     * @throws BadRequestException          with uploadError when an uploaded value held nothing usable
     * @throws InternalServerErrorException {@link ExceptionDomainAppleError#INT_APPLE_STORED_CREDENTIAL_UNREADABLE}
     *                                      when a stored value held nothing usable
     * @throws IllegalStateException        naming the label and uploadError's code when a configured value
     *                                      held nothing usable, which stops startup
     */
    public void ensureCredentialRead(Object credential, AppleCredentialSource source, String label,
                                     ExceptionDomainAppleError uploadError) {
        if (credential != null) {
            return;
        }
        if (source == AppleCredentialSource.UPLOAD) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleCredentialValidatorLogConstant.UPLOADED_CREDENTIAL_REFUSED, label, uploadError.getCode());
            throw new BadRequestException(uploadError);
        }
        if (source == AppleCredentialSource.CONFIGURATION) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleCredentialValidatorLogConstant.CONFIGURED_CREDENTIAL_UNUSABLE, label, uploadError.getCode());
            throw new IllegalStateException(
                    AppleConstant.CONFIGURED_CREDENTIAL_UNUSABLE.formatted(label, uploadError.getCode()));
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleCredentialValidatorLogConstant.STORED_CREDENTIAL_UNREADABLE, label, uploadError.getCode());
        throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE);
    }

    /**
     * Ensures a private key belongs to a certificate.
     *
     * @param keyMatches       whether a probe signed with the key verified with the certificate
     * @param source           where the key and the certificate come from
     * @param keyLabel         what the key is, such as "APNs private key"
     * @param certificateLabel what the certificate is, such as "APNs certificate"
     * @throws BadRequestException          {@link ExceptionDomainAppleError#API_APPLE_KEY_CERTIFICATE_MISMATCH}
     *                                      when an uploaded key does not belong to its certificate
     * @throws InternalServerErrorException {@link ExceptionDomainAppleError#INT_APPLE_STORED_KEY_CERTIFICATE_MISMATCH}
     *                                      when a stored key does not belong to its certificate
     * @throws IllegalStateException        naming both labels when a configured key does not belong to its
     *                                      certificate, which stops startup
     */
    public void ensureKeyMatchesCertificate(boolean keyMatches, AppleCredentialSource source, String keyLabel,
                                            String certificateLabel) {
        if (keyMatches) {
            return;
        }
        if (source == AppleCredentialSource.UPLOAD) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleCredentialValidatorLogConstant.UPLOADED_KEY_MISMATCH, keyLabel, certificateLabel);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_KEY_CERTIFICATE_MISMATCH);
        }
        if (source == AppleCredentialSource.CONFIGURATION) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleCredentialValidatorLogConstant.CONFIGURED_KEY_MISMATCH, keyLabel, certificateLabel);
            throw new IllegalStateException(
                    AppleConstant.CONFIGURED_KEY_MISMATCH.formatted(keyLabel, certificateLabel));
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleCredentialValidatorLogConstant.STORED_KEY_MISMATCH, keyLabel, certificateLabel);
        throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_STORED_KEY_CERTIFICATE_MISMATCH);
    }
}
