package com.korur.oba.connect.apple.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAuthorizationResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;

/**
 * Purpose:
 * Reads an order of the kid account, its authorization and its certificate chain.
 *
 * Bigger picture:
 * Each lookup takes the id and the kid account together, so another account's order answers 404
 * (NOT_APPLE_ACME_ORDER_FOUND) like a missing one. Each is a POST-as-GET: a non-empty payload answers 400
 * (API_APPLE_ACME_POST_AS_GET_PAYLOAD) instead of being dropped.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface AppleAcmeOrderQueryService {

    /**
     * Purpose:
     * Reads an order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order
     * @return the order object
     */
    AppleAcmeOrderResponse getOrder(UlakAcmePrincipal principal, UUID orderId);

    /**
     * Purpose:
     * Reads the authorization of an order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order, which is also the authorization id
     * @return the authorization object
     */
    AppleAcmeAuthorizationResponse getAuthorization(UlakAcmePrincipal principal, UUID orderId);

    /**
     * Purpose:
     * Reads the certificate chain of a VALID order: the Mac's certificate, then the device CA's.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order, which is also the certificate id
     * @return the chain, PEM
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_ACME_ORDER_FOUND when
     *         the account has no such order or it has no certificate yet
     */
    String getCertificateChain(UlakAcmePrincipal principal, UUID orderId);
}
