package com.korur.oba.apps.kaya.duty.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.duty.constant.DutyExceptionLogConstant;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.repository.DutyRepository;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Holds the checks of the duty domain: the duty exists in the organization.
 *
 * Bigger picture:
 * Called by the duty services as one step each, so every read and write refuses an unknown duty alike.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Component
@RequiredArgsConstructor
public class DutyValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DutyValidator.class);

    private final DutyRepository dutyRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the duty of the organization with this id, or refuses with 404.
     *
     * Bigger picture:
     * Another organization's duty is refused exactly like an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization of the request
     * @param dutyId         the duty id
     * @return the duty
     * @throws NotFoundException if the organization has no duty with this id
     */
    public Duty ensureDutyExists(UUID organizationId, UUID dutyId) {
        Optional<Duty> duty = dutyRepository.findByIdAndOrganizationId(dutyId, organizationId);
        // Another organization's duty reads as missing, so its existence does not leak.
        if (duty.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DutyExceptionLogConstant.DUTY_NOT_FOUND, dutyId);
            throw new NotFoundException(ExceptionDomainKayaError.NOT_DUTY_FOUND);
        }
        return duty.get();
    }
}
