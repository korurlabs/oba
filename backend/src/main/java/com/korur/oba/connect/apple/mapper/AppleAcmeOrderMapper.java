package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAuthorizationResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Builds the ACME order, authorization and challenge objects of an order row.
 *
 * Bigger picture:
 * An order has one authorization and one challenge, folded into the order row, so all three share the
 * order id in their URLs. The authorization and challenge are valid once the attestation passed (the
 * order is READY or VALID) and invalid with the order. The ClientIdentifier is echoed as the Mac sent
 * it, decrypted here; it is no secret to the Mac that ordered it. Called only inside a transaction of the
 * ACME order services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeOrderMapper {

    private final AppleAcmeUrlHelper appleAcmeUrlHelper;
    private final AESEncryptionService aesEncryptionService;

    /**
     * Purpose:
     * Builds the order object.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the order row
     * @return the order object
     */
    public AppleAcmeOrderResponse toOrderResponse(AppleAcmeOrder order) {
        String certificate = null;
        if (order.getStatus() == AppleAcmeOrderStatus.VALID) {
            certificate = buildUrl(order, AppleAcmeConstant.RESOURCE_CERTIFICATE);
        }
        return new AppleAcmeOrderResponse(
                order.getStatus().name().toLowerCase(Locale.ROOT),
                order.getExpiresAt(),
                List.of(buildIdentifier(order)),
                List.of(buildUrl(order, AppleAcmeConstant.RESOURCE_AUTHORIZATION)),
                buildUrl(order, AppleAcmeConstant.RESOURCE_FINALIZE),
                certificate);
    }

    /**
     * Purpose:
     * Builds the authorization object, with its one challenge.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the order row
     * @return the authorization object
     */
    public AppleAcmeAuthorizationResponse toAuthorizationResponse(AppleAcmeOrder order) {
        return new AppleAcmeAuthorizationResponse(
                selectAuthorizationStatus(order.getStatus()),
                order.getExpiresAt(),
                buildIdentifier(order),
                List.of(toChallengeResponse(order)));
    }

    /**
     * Purpose:
     * Builds the device-attest-01 challenge object.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the order row
     * @return the challenge object
     */
    public AppleAcmeChallengeResponse toChallengeResponse(AppleAcmeOrder order) {
        return new AppleAcmeChallengeResponse(
                AppleAcmeConstant.CHALLENGE_DEVICE_ATTEST,
                buildUrl(order, AppleAcmeConstant.RESOURCE_CHALLENGE),
                selectAuthorizationStatus(order.getStatus()),
                order.getChallengeToken());
    }

    private AppleAcmeIdentifier buildIdentifier(AppleAcmeOrder order) {
        return new AppleAcmeIdentifier(AppleAcmeConstant.IDENTIFIER_PERMANENT,
                aesEncryptionService.decrypt(order.getClientIdentifierEncrypted()));
    }

    private String buildUrl(AppleAcmeOrder order, String resource) {
        return appleAcmeUrlHelper.buildUrl(order.getConnectionId(), resource, order.getId());
    }

    private static String selectAuthorizationStatus(AppleAcmeOrderStatus status) {
        if (status == AppleAcmeOrderStatus.PENDING) {
            return AppleAcmeConstant.STATUS_PENDING;
        }
        if (status == AppleAcmeOrderStatus.INVALID) {
            return AppleAcmeConstant.STATUS_INVALID;
        }
        return AppleAcmeConstant.STATUS_VALID;
    }
}
