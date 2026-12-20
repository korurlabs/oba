package com.korur.oba.connect.apple.service;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;

/**
 * Purpose:
 * Places the ACME orders of a connection's accounts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface AppleAcmeOrderService {

    /**
     * Purpose:
     * Places an order for the ClientIdentifier the payload names.
     *
     * Bigger picture:
     * The ClientIdentifier resolves, by its hash, to a live enrollment request of the connection's
     * organization, whose serial the attestation must later prove. The order gets a fresh challenge token.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified new-order request of a kid account
     * @return the order
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException API_APPLE_ACME_PAYLOAD_MALFORMED
     *         or API_APPLE_ACME_IDENTIFIER_REJECTED
     */
    AppleAcmeCreatedOrder createOrder(UlakAcmePrincipal principal);
}
