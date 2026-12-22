package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;

/**
 * Purpose:
 * Handles the check-in messages of a managed Mac: Authenticate, TokenUpdate and CheckOut, which move its
 * enrollment through PENDING, AUTHENTICATED, ACTIVE and INACTIVE; and its connect messages, which report
 * on its commands and fetch the next one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceCheckInServiceImpl
 */
public interface DeviceCheckInService {

    /**
     * Purpose:
     * Applies an Authenticate: a PENDING enrollment whose attested serial number and UDID the Mac reports
     * becomes AUTHENTICATED, and the device records what the Mac says about itself.
     *
     * Bigger picture:
     * Each message runs in one transaction that first locks the device row and then re-reads the
     * signer's enrollment, so no two transitions of one Mac interleave and a message never acts on a
     * state the signature check saw but that changed since. A message the state machine does not allow
     * changes nothing. UserAuthenticate is the Authenticate of a user channel and answers 410.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified signer: organization, connection, device and enrollment
     * @param message   the Authenticate or UserAuthenticate message read from the body
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the enrollment's
     *         state, the attested identity or the push topic does not allow the message
     * @throws com.korur.oba.dojo.exception.internal.business.GoneException DEV_STA_003 for a message of a
     *         user channel
     */
    void authenticate(UlakDevicePrincipal principal, DeviceCheckInMessage message);

    /**
     * Purpose:
     * Applies a TokenUpdate: stores the push token, push magic and topic, first promoting the enrollment
     * to ACTIVE when it is not ACTIVE yet and ending the Mac's older ACTIVE enrollment.
     *
     * Bigger picture:
     * A first enrollment promotes from AUTHENTICATED, a renewal from PENDING. The older enrollment ends
     * only now, so the old certificate keeps working until the new one is proven in use. The promotion
     * queues the Mac's first inventory, so its details show right after enrollment.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param principal the verified signer
     * @param message   the TokenUpdate message read from the body
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the enrollment's
     *         state, the renewed enrollment or the push topic does not allow the message
     * @throws com.korur.oba.dojo.exception.internal.business.GoneException DEV_STA_003 for a TokenUpdate
     *         of a user channel
     */
    void updateToken(UlakDevicePrincipal principal, DeviceCheckInMessage message);

    /**
     * Purpose:
     * Applies a CheckOut: ends the Mac's management after it reports that its management profile was
     * removed.
     *
     * Bigger picture:
     * A renewal not promoted yet is promoted first, so the CheckOut ends the identity the Mac uses. Every
     * enrollment that never became ACTIVE is voided and the enrollment's open commands are cancelled, so
     * nothing acts on the Mac afterwards; the device keeps its row and history as UNENROLLED.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified signer
     * @param message   the CheckOut message read from the body
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the enrollment's
     *         state or the renewed enrollment does not allow the message
     * @throws com.korur.oba.dojo.exception.internal.business.GoneException DEV_STA_003 for a CheckOut of a
     *         user channel
     */
    void checkOut(UlakDevicePrincipal principal, DeviceCheckInMessage message);

    /**
     * Purpose:
     * Answers a DeclarativeManagement check-in with the JSON body Apple specifies for the tokens,
     * declaration-items and declaration/{class}/{identifier} endpoints, and stores the report sent to the
     * status endpoint, which is answered with an empty body.
     *
     * Bigger picture:
     * Only a managed Mac is answered, and only with its own organization's declarations; the organization
     * and device come from the verified signer and never from the message, so a report is filed under the
     * Mac that signed it. A renewal not promoted yet is promoted first, like on
     * any other signed message but Authenticate, so the Mac's first sync on its new certificate is answered.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param principal the verified signer
     * @param message   the DeclarativeManagement message, with an endpoint Ulak answers
     * @return the JSON body of the TokensResponse, DeclarationItemsResponse or declaration; empty for a
     *         status report
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the device or
     *         enrollment is missing, the enrollment is neither ACTIVE nor a renewal, or the renewed
     *         enrollment does not allow the promotion
     * @throws com.korur.oba.dojo.exception.internal.business.GoneException DEV_STA_003 for a message of a
     *         user channel
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_005 for a
     *         declaration the organization does not have
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException DEV_API_002 for a status
     *         report that is not JSON
     */
    Optional<byte[]> answerDeclarativeManagement(UlakDevicePrincipal principal, DeviceCheckInMessage message);

    /**
     * Purpose:
     * Applies a connect: records the Mac's status for the command it reports on and hands out its next
     * command.
     *
     * Bigger picture:
     * A renewal not promoted yet is promoted first, which moves the renewed enrollment's open commands to
     * it, so a report on one of them is not lost. Acknowledged stores the result encrypted, Error and
     * CommandFormatError store the ErrorChain, and NotNow keeps the command open. The next command is the
     * oldest one of the enrollment the Mac has not answered: QUEUED, SENT but never answered, or NOT_NOW.
     * NOT_NOW commands are offered only on Idle, which is how Apple's client says it can run them again,
     * so the Mac is never handed back what it declined while it is still busy. A command whose stored
     * payload cannot be decrypted or read ends as COMMAND_FORMAT_ERROR and the next one is taken, so one
     * broken payload never blocks the queue, nor loses the report of the same connect.
     * An acknowledged DeviceInformation, SecurityInfo, InstalledApplicationList or ProfileList answer is
     * stored as the device's inventory in the same transaction, so the command is never acknowledged
     * without its answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param principal the verified signer
     * @param message   the connect message read from the body
     * @return the next command as the property list body the Mac receives, now SENT; empty when the Mac
     *         has none
     * @throws com.korur.oba.dojo.exception.internal.auth.UnauthorizedException when the enrollment's
     *         state or the renewed enrollment does not allow a connect, or the report names no command of
     *         the enrollment awaiting the Mac's answer
     */
    Optional<byte[]> connect(UlakDevicePrincipal principal, DeviceConnectMessage message);
}
