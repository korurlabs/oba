package com.korur.oba.shrine.keysequence.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.keysequence.constant.KeySequenceConstant;
import com.korur.oba.shrine.keysequence.constant.exception.KeySequenceExceptionLogConstant;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixRequest;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixesUpdateRequest;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.exception.ExceptionDomainKeySequenceError;

/**
 * Purpose:
 * Checks the business rules of a key prefix update that a field annotation can not check.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.shrine.keysequence.service.impl.KeySequenceServiceImpl#updatePrefixes} before any
 * prefix is saved, so a refused update writes nothing. Failures are logged at warn level, because they are client
 * errors, not faults.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class KeySequenceValidator {

    // Tags every log line of this validator with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeySequenceValidator.class);

    // Logs each refused update.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses an update that names the same kind more than once.
     *
     * Bigger picture:
     * With a kind given twice, the saved prefix would depend on the order of the list, so the update is refused
     * instead of letting the last entry win silently.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param request        the prefix update, already checked by its field annotations
     * @throws ValidationException {@link ExceptionDomainKeySequenceError#VAL_KIND_DUPLICATE} (KSQ_VAL_001) when a
     *         kind appears more than once
     */
    public void ensureKindsUnique(UUID organizationId, KeySequencePrefixesUpdateRequest request) {
        Set<KeySequenceKind> seen = EnumSet.noneOf(KeySequenceKind.class);
        for (KeySequencePrefixRequest entry : request.prefixes()) {
            // A kind already seen means the list names it twice.
            if (!seen.add(entry.kind())) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, KeySequenceExceptionLogConstant.KIND_DUPLICATE,
                        organizationId, entry.kind());
                throw new ValidationException(ExceptionDomainKeySequenceError.VAL_KIND_DUPLICATE,
                        Map.of(KeySequenceConstant.FIELD_KIND, entry.kind()));
            }
        }
    }
}
