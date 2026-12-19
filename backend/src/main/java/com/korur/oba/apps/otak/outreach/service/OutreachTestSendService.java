package com.korur.oba.apps.otak.outreach.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendConversionRequest;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachTestSendRequest;
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write side of the test sends of an organization's outreaches: a rehearsal of a MAIL
 * outreach's mail, sent to an internal address while the outreach itself stays as it is.
 *
 * @see com.korur.oba.apps.otak.outreach.service.impl.OutreachTestSendServiceImpl
 * @see OutreachTestSendQueryService
 */
public interface OutreachTestSendService {

    /**
     * Sends the current mail of a DRAFT or FAILED MAIL outreach as a test to an internal
     * address, from a mail sender of the organization, and keeps a record of what was sent.
     * The outreach is neither claimed nor changed. Nothing is stored when the send fails.
     *
     * Called by
     * {@link com.korur.oba.apps.otak.outreach.controller.OutreachTestSendController#sendOutreachTest}.
     *
     * @param organizationId the organization that owns the outreach, from the checked request header
     * @param user           the admin or owner who sends the test
     * @param outreachId     the outreach identifier
     * @param request        the mail sender and the internal recipient
     * @return the stored test send
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#NOT_OUTREACH_FOUND} or
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#NOT_MAIL_SENDER_FOUND}
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#STA_OUTREACH_NOT_EDITABLE}
     *         when the outreach is SENT
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_ACTION_NOT_FOR_TYPE},
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_TEST_RECIPIENT_NOT_INTERNAL},
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SHARED_MAILBOX_NOT_FOUND} or
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_ATTACHMENTS_TOO_LARGE}
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException
     *         a Microsoft Graph code when the mailbox lookup or the send fails
     */
    OutreachTestSendResponse send(UUID organizationId, User user, UUID outreachId, OutreachTestSendRequest request);

    /**
     * Turns a sent rehearsal outreach into a test send of the real outreach it rehearsed, then
     * deletes the rehearsal with its mail and the mail's attachment files, in one transaction.
     * The test send keeps the rehearsal's subject, plain-text body, attachment names, recipient,
     * send time, sender and that sender's current address. Any failure rolls the whole
     * conversion back.
     *
     * Called by
     * {@link com.korur.oba.apps.otak.outreach.controller.OutreachTestSendController#convertOutreachToTestSend}.
     *
     * @param organizationId the organization that owns both outreaches, from the checked request header
     * @param user           the admin or owner who converts the outreach
     * @param outreachId     the sent rehearsal outreach, deleted by the conversion
     * @param request        the outreach that receives the test send
     * @return the stored test send, under the target outreach
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#NOT_OUTREACH_FOUND} when the
     *         organization has either outreach not
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#STA_OUTREACH_NOT_EDITABLE}
     *         when the rehearsal is not SENT
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.dojo.exception.enums.ExceptionValidationError#VALIDATION} when the target is
     *         the rehearsal itself,
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_ACTION_NOT_FOR_TYPE} when
     *         either outreach is not MAIL, or
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_TEST_RECIPIENT_NOT_INTERNAL}
     *         when the rehearsal went to an address outside the organization
     */
    OutreachTestSendResponse convert(UUID organizationId, User user, UUID outreachId,
                                     OutreachTestSendConversionRequest request);
}
