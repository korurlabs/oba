package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.service.AppleAcmeNonceServiceLogConstant;
import com.korur.oba.connect.apple.entity.AppleAcmeNonce;
import com.korur.oba.connect.apple.repository.AppleAcmeNonceRepository;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

@Service
@RequiredArgsConstructor
@Transactional
public class AppleAcmeNonceServiceImpl implements AppleAcmeNonceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeNonceServiceImpl.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppleAcmeNonceRepository appleAcmeNonceRepository;
    private final LoggingService loggingService;

    @Override
    public String issueNonce(UUID organizationId, UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeNonceServiceLogConstant.NONCE_ISSUING,
                connectionId);
        Instant now = Instant.now();
        // Drop the connection's nonces that expired unused, so the table holds only live ones.
        int expired = appleAcmeNonceRepository.deleteExpired(connectionId, now);
        // Store a fresh random nonce bound to the connection.
        AppleAcmeNonce nonce = appleAcmeNonceRepository.save(buildNonce(organizationId, connectionId, now));
        // Record the issue without the value.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeNonceServiceLogConstant.NONCE_ISSUED,
                connectionId, expired);
        return nonce.getNonce();
    }

    @Override
    public boolean spendNonce(UUID connectionId, String nonce) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeNonceServiceLogConstant.NONCE_SPENDING,
                connectionId);
        // One DELETE spends a live nonce of this connection; a second request with it deletes nothing.
        int spent = appleAcmeNonceRepository.spendLiveNonce(nonce, connectionId, Instant.now());
        // Record whether it was accepted.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeNonceServiceLogConstant.NONCE_SPENT,
                connectionId, spent == 1);
        return spent == 1;
    }

    private static AppleAcmeNonce buildNonce(UUID organizationId, UUID connectionId, Instant now) {
        byte[] random = new byte[AppleAcmeConstant.NONCE_BYTES];
        RANDOM.nextBytes(random);
        return AppleAcmeNonce.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .nonce(Base64.getUrlEncoder().withoutPadding().encodeToString(random))
                .expiresAt(now.plus(AppleAcmeConstant.NONCE_LIFETIME))
                .build();
    }
}
