package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.service.AppleAcmeAccountServiceLogConstant;
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

@Service
@RequiredArgsConstructor
@Transactional
public class AppleAcmeAccountServiceImpl implements AppleAcmeAccountService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeAccountServiceImpl.class);

    private final AppleAcmeAccountRepository appleAcmeAccountRepository;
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

    private static Optional<String> selectKey(Optional<AppleAcmeAccount> account) {
        if (account.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(account.get().getPublicJwk());
    }
}
