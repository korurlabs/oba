package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.validator.AppleAcmeOrderValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;

/**
 * Purpose:
 * Checks ACME orders: what a new order may name, who may read an order, and that a read carries no payload.
 *
 * Bigger picture:
 * An order binds one Mac to one live enrollment request of the connection's organization, so it names
 * exactly one permanent-identifier, the ClientIdentifier. Every order resource is looked up by its id and
 * the kid account together, so an order of another account answers 404 like a missing one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeOrderValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeOrderValidator.class);

    private final AppleAcmeOrderRepository appleAcmeOrderRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a new order names exactly one permanent-identifier and returns its value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param accountId the account placing the order
     * @param request   the new-order payload
     * @return the ClientIdentifier
     * @throws BadRequestException API_APPLE_ACME_IDENTIFIER_REJECTED for any other set of identifiers
     */
    public String ensureSingleClientIdentifier(UUID accountId, AppleAcmeNewOrderRequest request) {
        List<AppleAcmeIdentifier> identifiers = request.identifiers();
        if (identifiers == null || identifiers.size() != 1 || !isClientIdentifier(identifiers.get(0))) {
            int count = 0;
            if (identifiers != null) {
                count = identifiers.size();
            }
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.IDENTIFIERS_REFUSED,
                    accountId, count);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_IDENTIFIER_REJECTED);
        }
        return identifiers.get(0).value();
    }

    /**
     * Purpose:
     * Ensures the ClientIdentifier resolved to a live enrollment request of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param accountId the account placing the order
     * @param request   the live request, if any
     * @return the live request
     * @throws BadRequestException API_APPLE_ACME_IDENTIFIER_REJECTED when there is none
     */
    public LiveEnrollmentRequest ensureLiveRequest(UUID accountId, Optional<LiveEnrollmentRequest> request) {
        if (request.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.REQUEST_NOT_LIVE,
                    accountId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_IDENTIFIER_REJECTED);
        }
        return request.get();
    }

    /**
     * Purpose:
     * Loads an order of the kid account.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param orderId   the order, authorization or challenge id of the path
     * @param accountId the kid account
     * @return the order
     * @throws NotFoundException NOT_APPLE_ACME_ORDER_FOUND when the account has no such order
     */
    public AppleAcmeOrder ensureOrderOfAccount(UUID orderId, UUID accountId) {
        Optional<AppleAcmeOrder> order = appleAcmeOrderRepository.findByIdAndAccountId(orderId, accountId);
        if (order.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.ORDER_NOT_FOUND,
                    orderId, accountId);
            throw new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_ACME_ORDER_FOUND);
        }
        return order.get();
    }

    /**
     * Purpose:
     * Ensures a read of an order resource is a POST-as-GET, whose payload is the empty string.
     *
     * Bigger picture:
     * A payload sent to a read-only resource would otherwise be answered as a read and dropped without a
     * trace, so a client that meant to change the resource would poll until its order expired.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param resource  the order resource being read
     * @param accountId the kid account
     * @param payload   the verified JWS payload
     * @throws BadRequestException API_APPLE_ACME_POST_AS_GET_PAYLOAD when the payload is not empty
     */
    public void ensurePostAsGet(String resource, UUID accountId, String payload) {
        if (payload.isEmpty()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleAcmeOrderValidatorLogConstant.POST_AS_GET_PAYLOAD_REFUSED, resource, accountId);
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_POST_AS_GET_PAYLOAD);
    }

    private static boolean isClientIdentifier(AppleAcmeIdentifier identifier) {
        return identifier != null
                && AppleAcmeConstant.IDENTIFIER_PERMANENT.equals(identifier.type())
                && identifier.value() != null
                && !identifier.value().isBlank();
    }
}
