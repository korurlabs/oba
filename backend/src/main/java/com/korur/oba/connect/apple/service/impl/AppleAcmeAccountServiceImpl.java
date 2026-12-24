package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWK;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.text.ParseException;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.service.AppleAcmeAccountServiceLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAccountRegistration;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewAccountRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleAcmePayloadHelper;
import com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.connect.apple.validator.AppleAcmeRequestValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

@Service
@RequiredArgsConstructor
@Transactional
public class AppleAcmeAccountServiceImpl implements AppleAcmeAccountService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeAccountServiceImpl.class);

    private final AppleAcmeAccountRepository appleAcmeAccountRepository;
    private final AppleAcmePayloadHelper appleAcmePayloadHelper;
    private final AppleAcmeRequestValidator appleAcmeRequestValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findAccountKey(UUID connectionId, UUID accountId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeAccountServiceLogConstant.ACCOUNT_KEY_FINDING,
                accountId, connectionId);
        // Only an account registered under this connection counts.
        Optional<AppleAcmeAccount> account = appleAcmeAccountRepository.findByIdAndConnectionId(accountId,
                connectionId);
        // Hand out the public key alone.
        Optional<String> key = selectKey(account);
        // Record whether it was found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeAccountServiceLogConstant.ACCOUNT_KEY_FOUND,
                accountId, key.isPresent());
        return key;
    }

    // Without a surrounding transaction the insert commits or rolls back alone, so after losing a race
    // to a concurrent new-account with the same key the winner's row can still be read.
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AppleAcmeAccountRegistration registerAccount(UlakAcmePrincipal principal) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeAccountServiceLogConstant.ACCOUNT_REGISTERING,
                principal.connectionId());
        // Read what the Mac asked for.
        AppleAcmeNewAccountRequest request =
                appleAcmePayloadHelper.readPayload(principal.payload(), AppleAcmeNewAccountRequest.class);
        // A key has one account per connection, found by its thumbprint.
        String thumbprint = computeThumbprint(principal.connectionId(), principal.accountKey());
        Optional<AppleAcmeAccount> existing =
                appleAcmeAccountRepository.findByConnectionIdAndJwkThumbprint(principal.connectionId(), thumbprint);
        // Without one, the request must allow creating it.
        appleAcmeRequestValidator.ensureAccountMayBeCreated(principal.connectionId(), request, existing);
        // Answer the existing account, or store the key as a new one.
        AppleAcmeAccountRegistration registration = selectOrCreate(existing, principal, thumbprint);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeAccountServiceLogConstant.ACCOUNT_REGISTERED,
                registration.accountId(), registration.created());
        return registration;
    }

    private AppleAcmeAccountRegistration selectOrCreate(Optional<AppleAcmeAccount> existing,
                                                        UlakAcmePrincipal principal, String thumbprint) {
        if (existing.isPresent()) {
            return new AppleAcmeAccountRegistration(existing.get().getId(), false);
        }
        AppleAcmeAccount account = AppleAcmeAccount.builder()
                .organizationId(principal.organizationId())
                .connectionId(principal.connectionId())
                .jwkThumbprint(thumbprint)
                .publicJwk(principal.accountKey())
                .build();
        try {
            AppleAcmeAccount saved = appleAcmeAccountRepository.saveAndFlush(account);
            return new AppleAcmeAccountRegistration(saved.getId(), true);
        } catch (DataIntegrityViolationException exception) {
            // Only the one-account-per-key constraint means a concurrent request stored this key first;
            // anything else is a fault.
            String violatedConstraint = null;
            Throwable cause = exception;
            while (cause != null && violatedConstraint == null) {
                if (cause instanceof ConstraintViolationException violation) {
                    violatedConstraint = violation.getConstraintName();
                }
                cause = cause.getCause();
            }
            if (!AppleAcmeConstant.ACCOUNT_KEY_UNIQUE_CONSTRAINT.equalsIgnoreCase(violatedConstraint)) {
                throw exception;
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeAccountServiceLogConstant.ACCOUNT_RACE_LOST,
                    principal.connectionId());
            AppleAcmeAccount winner = appleAcmeAccountRepository
                    .findByConnectionIdAndJwkThumbprint(principal.connectionId(), thumbprint)
                    .orElseThrow(() -> exception);
            return new AppleAcmeAccountRegistration(winner.getId(), false);
        }
    }

    private String computeThumbprint(UUID connectionId, String accountKey) {
        try {
            // RFC 7638 thumbprint, SHA-256 in base64url: 43 characters.
            return JWK.parse(accountKey).computeThumbprint().toString();
        } catch (ParseException | JOSEException e) {
            // The filter verified a signature with this very key, so a failure here is a server fault.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AppleAcmeAccountServiceLogConstant.ACCOUNT_KEY_THUMBPRINT_FAILED, e, connectionId);
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_ACME_ACCOUNT_KEY_UNREADABLE);
        }
    }

    private static Optional<String> selectKey(Optional<AppleAcmeAccount> account) {
        if (account.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(account.get().getPublicJwk());
    }
}
