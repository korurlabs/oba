package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.service.AppleAcmeOrderQueryServiceLogConstant;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAuthorizationResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.mapper.AppleAcmeOrderMapper;
import com.korur.oba.connect.apple.service.AppleAcmeOrderQueryService;
import com.korur.oba.connect.apple.validator.AppleAcmeOrderValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AppleAcmeOrderQueryServiceImpl implements AppleAcmeOrderQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeOrderQueryServiceImpl.class);

    private final AppleAcmeOrderValidator appleAcmeOrderValidator;
    private final AppleAcmeOrderMapper appleAcmeOrderMapper;
    private final LoggingService loggingService;

    @Override
    public AppleAcmeOrderResponse getOrder(UlakAcmePrincipal principal, UUID orderId) {
        // Only an empty payload reads an order of the kid account.
        AppleAcmeOrder order = loadOrder(AppleAcmeConstant.RESOURCE_ORDER, principal, orderId);
        // Build its order object.
        AppleAcmeOrderResponse response = appleAcmeOrderMapper.toOrderResponse(order);
        logRead(AppleAcmeConstant.RESOURCE_ORDER, principal, orderId, response.status());
        return response;
    }

    @Override
    public AppleAcmeAuthorizationResponse getAuthorization(UlakAcmePrincipal principal, UUID orderId) {
        // Only an empty payload reads an order of the kid account.
        AppleAcmeOrder order = loadOrder(AppleAcmeConstant.RESOURCE_AUTHORIZATION, principal, orderId);
        // Build its authorization object.
        AppleAcmeAuthorizationResponse response = appleAcmeOrderMapper.toAuthorizationResponse(order);
        logRead(AppleAcmeConstant.RESOURCE_AUTHORIZATION, principal, orderId, response.status());
        return response;
    }

    @Override
    public AppleAcmeChallengeResponse getChallenge(UlakAcmePrincipal principal, UUID orderId) {
        // Only an empty payload reads an order of the kid account.
        AppleAcmeOrder order = loadOrder(AppleAcmeConstant.RESOURCE_CHALLENGE, principal, orderId);
        // Build its challenge object.
        AppleAcmeChallengeResponse response = appleAcmeOrderMapper.toChallengeResponse(order);
        logRead(AppleAcmeConstant.RESOURCE_CHALLENGE, principal, orderId, response.status());
        return response;
    }

    private AppleAcmeOrder loadOrder(String resource, UlakAcmePrincipal principal, UUID orderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderQueryServiceLogConstant.ORDER_READING,
                resource, orderId, principal.accountId());
        appleAcmeOrderValidator.ensurePostAsGet(resource, principal.accountId(), principal.payload());
        return appleAcmeOrderValidator.ensureOrderOfAccount(orderId, principal.accountId());
    }

    private void logRead(String resource, UlakAcmePrincipal principal, UUID orderId, String status) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderQueryServiceLogConstant.ORDER_READ,
                resource, orderId, principal.accountId(), status);
    }
}
