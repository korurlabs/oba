package com.korur.oba.connect.apple.service;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Places the ACME orders of a connection's accounts and takes their attestations.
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

    /**
     * Purpose:
     * Answers the device-attest-01 challenge of an order of the kid account.
     *
     * Bigger picture:
     * A POST-as-GET, or a request after the challenge passed, answers the challenge as it stands. A
     * payload with an attestation object is verified against Apple's root and the order: on success the
     * order becomes READY with the attested UDID and key hash; on any refusal nothing changes, so a
     * failed attempt never closes the order. The order is locked while the answer is checked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order, which is also the challenge id
     * @return the challenge
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_ACME_ORDER_FOUND
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException API_APPLE_ACME_PAYLOAD_MALFORMED,
     *         API_APPLE_ACME_ORDER_EXPIRED or API_APPLE_ACME_ATTESTATION_REFUSED
     */
    AppleAcmeChallengeResponse answerChallenge(UlakAcmePrincipal principal, UUID orderId);

    /**
     * Purpose:
     * Finalizes a READY order of the kid account: issues the Mac's identity certificate and binds it to a
     * PENDING enrollment.
     *
     * Bigger picture:
     * Issuance runs synchronously under the row locks of the connection and then the order, the order a
     * connection delete takes too: a second finalize waits and finds the order VALID, and a delete either
     * waits and sees the new enrollment or runs first and leaves no connection to issue from. The
     * certificate request must be signed by the attested key. The enrollment, the closing of every
     * unused request of the serial and the VALID order commit together, so a failure leaves the order
     * READY and nothing issued.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified request of a kid account
     * @param orderId   the order
     * @return the VALID order, naming its certificate URL
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_ACME_ORDER_FOUND or
     *         NOT_APPLE_CONNECTION_FOUND
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException API_APPLE_ACME_ORDER_NOT_READY,
     *         API_APPLE_ACME_ORDER_EXPIRED, API_APPLE_ACME_PAYLOAD_MALFORMED or API_APPLE_ACME_CSR_REFUSED
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_002 when the
     *         enrollment request expired or was used meanwhile, answered unauthorized
     */
    AppleAcmeOrderResponse finalizeOrder(UlakAcmePrincipal principal, UUID orderId);
}
