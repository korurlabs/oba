package com.korur.oba.apps.otak.mail.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.mail.dto.request.MailRequest;
import com.korur.oba.apps.otak.mail.entity.Mail;

/**
 * Writes the mail of a MAIL outreach: create it from a mail template or by hand, change it and
 * delete it with its attachments. The attachments themselves are written through
 * {@link com.korur.oba.shrine.storage.service.attachment.AttachmentService}.
 *
 * No method checks the outreach status. The only caller is
 * {@link com.korur.oba.apps.otak.outreach.service.impl.OutreachServiceImpl}, which calls in only
 * after {@link com.korur.oba.apps.otak.outreach.validator.OutreachValidator#ensureEditable} under
 * the outreach row lock, so that lock stays the one edit gate of a mail.
 *
 * @see MailQueryService
 */
public interface MailService {

    /**
     * Creates a mail of the relation as a copy of a mail template's subject, body and
     * language, recording the template as its source.
     *
     * @param organizationId the organization the caller acts in
     * @param relationId     the relation of the outreach, already checked in the organization
     * @param mailTemplateId the mail template to copy
     * @param signatureTemplateId the SIGNATURE document template of the mail, in the language of
     *                            the mail template, or null for none
     * @return the saved mail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#NOT_MAIL_TEMPLATE_FOUND}
     *         (OTK_NOT_010) if the organization has no such mail template
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError#NOT_DOCUMENT_TEMPLATE_FOUND}
     *         (DOC_NOT_001) if the organization has no template with the signature id
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SIGNATURE_NOT_USABLE}
     *         (OTK_VAL_018) if the signature template is not a SIGNATURE template with its HTML, or
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SIGNATURE_LANGUAGE_MISMATCH}
     *         (OTK_VAL_019) if it is in another language than the mail
     */
    Mail createFromTemplate(UUID organizationId, UUID relationId, UUID mailTemplateId, UUID signatureTemplateId);

    /**
     * Creates a mail of the relation written by hand, without a template link.
     *
     * @param organizationId the organization the caller acts in
     * @param relationId     the relation of the outreach, already checked in the organization
     * @param request        the subject, body and language
     * @param signatureTemplateId the SIGNATURE document template of the mail, in the request's
     *                            language, or null for none
     * @return the saved mail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError#NOT_DOCUMENT_TEMPLATE_FOUND}
     *         (DOC_NOT_001) if the organization has no template with the signature id
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SIGNATURE_NOT_USABLE}
     *         (OTK_VAL_018) if the signature template is not a SIGNATURE template with its HTML, or
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SIGNATURE_LANGUAGE_MISMATCH}
     *         (OTK_VAL_019) if it is in another language than the mail
     */
    Mail create(UUID organizationId, UUID relationId, MailRequest request, UUID signatureTemplateId);

    /**
     * Replaces the subject, body, language and signature of a mail, a full update: a null
     * signature removes it.
     *
     * @param organizationId the organization the caller acts in
     * @param mailId         the mail identifier
     * @param request        the new subject, body and language
     * @param signatureTemplateId the SIGNATURE document template of the mail, in the request's
     *                            language, or null for none
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.dojo.exception.enums.ExceptionNotFoundError#RESOURCE_FOUND} if the
     *         organization has no such mail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError#NOT_DOCUMENT_TEMPLATE_FOUND}
     *         (DOC_NOT_001) if the organization has no template with the signature id
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SIGNATURE_NOT_USABLE}
     *         (OTK_VAL_018) if the signature template is not a SIGNATURE template with its HTML, or
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#VAL_SIGNATURE_LANGUAGE_MISMATCH}
     *         (OTK_VAL_019) if it is in another language than the mail
     */
    void update(UUID organizationId, UUID mailId, MailRequest request, UUID signatureTemplateId);

    /**
     * Deletes a mail and the attachments that have the mail as parent. The caller deletes and
     * flushes the outreach row first, because its foreign key to the mail has no cascade.
     *
     * @param organizationId the organization the caller acts in
     * @param mailId         the mail identifier
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.dojo.exception.enums.ExceptionNotFoundError#RESOURCE_FOUND} if the
     *         organization has no such mail
     */
    void delete(UUID organizationId, UUID mailId);
}
