package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.constant.StalwartMailConstant;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSubmission;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
import static com.korur.oba.connect.stalwart.constant.client.StalwartSubmissionClientLogConstant.*;

/**
 * Writes and sends mail on the Stalwart server with the JMAP submission methods. Every method takes the signed-in
 * user's own token, so the server decides which addresses that user may send from.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartSubmissionClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartSubmissionClient.class);

    // How JMAP names something the same request creates.

    private final StalwartJmapClient jmapClient;
    private final StalwartAnswerReader answerReader;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param jmapClient     sends the methods
     * @param objectMapper   reads their answers
     * @param loggingService the logging service
     */
    public StalwartSubmissionClient(StalwartJmapClient jmapClient, ObjectMapper objectMapper,
                                    LoggingService loggingService) {
        this.jmapClient = jmapClient;
        this.answerReader = new StalwartAnswerReader(objectMapper, loggingService);
        this.loggingService = loggingService;
    }

    /**
     * Lists the addresses the user may send from.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the user's own mailbox
     * @return the addresses
     */
    public List<StalwartIdentity> listIdentities(String accessToken, String accountId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, IDENTITIES_LISTING, accountId);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(
                new StalwartMethodCall(METHOD_IDENTITY_GET, Map.of(FIELD_ACCOUNT_ID, accountId), CALL_IDENTITIES)))
                .find(CALL_IDENTITIES);
        List<StalwartIdentity> identities = selectIdentities(answer);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, IDENTITIES_LISTED, identities.size(), accountId);
        return identities;
    }

    /**
     * Creates a mail without sending it.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the user's own mailbox
     * @param email       the mail
     * @return its id
     * @throws ValidationException VAL_ATTACHMENTS_TOO_LARGE when its files are too large together
     * @throws BadGatewayException when the server refuses it
     */
    public String createEmail(String accessToken, String accountId, StalwartNewEmail email) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_CREATING, accountId);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email))).find(CALL_MAIL);
        ensureCreated(accountId, answer);
        String emailId = answer.path(FIELD_CREATED).path(CALL_MAIL).path(FIELD_ID).asString("");
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_CREATED, emailId);
        return emailId;
    }

    /**
     * Creates a mail among the drafts and sends it. The server keeps it back for a few seconds, in which it can
     * still be canceled, and moves it to Sent.
     *
     * @param accessToken  the signed-in user's own access token
     * @param accountId    the user's own mailbox
     * @param email        the mail, in the drafts folder
     * @param identity     the address it is sent from
     * @param sentFolderId the folder it moves to
     * @param holdSeconds  how long the server keeps it back
     * @return the mail and its sending
     * @throws ValidationException VAL_ATTACHMENTS_TOO_LARGE when its files are too large together
     * @throws StalwartOutcomeUnknownException when nobody knows whether the server took the mail
     * @throws BadGatewayException when the server was not reached or cannot create the mail
     */
    public StalwartSentEmail sendEmail(String accessToken, String accountId, StalwartNewEmail email,
                                       StalwartIdentity identity, String sentFolderId, int holdSeconds) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENDING, accountId);
        // Create the mail and hand it over in one request, so neither happens without the other being tried
        StalwartMethodCall send = new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_CREATE, Map.of(CALL_SENDING, Map.of(
                        FIELD_IDENTITY_ID, identity.id(),
                        FIELD_EMAIL_ID, VALUE_CREATED_HERE + CALL_MAIL,
                        FIELD_ENVELOPE, buildEnvelope(email, identity, holdSeconds))),
                FIELD_ON_SUCCESS_UPDATE_EMAIL, Map.of(VALUE_CREATED_HERE + CALL_SENDING, buildSentPatch(sentFolderId))),
                CALL_SENDING);
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email), send));
        // The mail exists from here on, also when the server refuses to send it
        ensureCreated(accountId, answers.find(CALL_MAIL));
        String emailId = answers.find(CALL_MAIL).path(FIELD_CREATED).path(CALL_MAIL).path(FIELD_ID).asString("");
        String submissionId = findSubmissionId(accountId, answers.find(CALL_SENDING));
        String refusal = null;
        if (submissionId == null) {
            refusal = answers.find(CALL_SENDING).path(FIELD_NOT_CREATED).path(CALL_SENDING).path(FIELD_DESCRIPTION).asString("");
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENT, emailId, submissionId);
        return new StalwartSentEmail(emailId, submissionId, refusal);
    }

    /**
     * Finds a mail that was created before, by the id it carries to its recipients. Only the latest mails are looked
     * through: this is for a request that is sent a second time, and the server's own search knows a new mail late.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the user's own mailbox
     * @param folderIds   the folders to look in
     * @param messageId   the id the mail carries
     * @return the mail, or empty when it is not among the latest
     */
    public Optional<StalwartEmail> findRecentEmail(String accessToken, String accountId, List<String> folderIds,
                                                   String messageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_FINDING, accountId);
        List<Map<String, Object>> folders = new ArrayList<>();
        for (String folderId : folderIds) {
            folders.add(Map.of(FIELD_IN_MAILBOX, folderId));
        }
        StalwartMethodCall findLatest = new StalwartMethodCall(METHOD_EMAIL_QUERY, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_FILTER, Map.of(FIELD_OPERATOR, VALUE_OR, FIELD_CONDITIONS, folders),
                FIELD_SORT, List.of(Map.of(FIELD_PROPERTY, FIELD_RECEIVED_AT, FIELD_IS_ASCENDING, false)),
                FIELD_LIMIT, StalwartMailConstant.RECENT_LIMIT), CALL_LATEST);
        StalwartMethodCall readFound = new StalwartMethodCall(METHOD_EMAIL_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, CALL_LATEST, FIELD_NAME, METHOD_EMAIL_QUERY, FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, StalwartMailConstant.IDENTITY_PROPERTIES), CALL_MAIL);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_MAIL, List.of(findLatest, readFound))
                .find(CALL_MAIL);
        // The one with that id
        Optional<StalwartEmail> email = selectEmail(answer, messageId);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_FOUND, accountId, email.isPresent());
        return email;
    }

    /**
     * Finds the sending of a mail. One that was canceled is only answered when there is no other.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the user's own mailbox
     * @param emailId     the mail
     * @return its sending, or empty when it was never sent
     */
    public Optional<StalwartSubmission> findSubmission(String accessToken, String accountId, String emailId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_FINDING, emailId);
        StalwartMethodCall findOfMail = new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_QUERY, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_FILTER, Map.of(FIELD_EMAIL_IDS, List.of(emailId))), CALL_FOUND);
        StalwartMethodCall readFound = new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, CALL_FOUND, FIELD_NAME, METHOD_EMAIL_SUBMISSION_QUERY, FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, List.of(FIELD_ID, FIELD_UNDO_STATUS, FIELD_DELIVERY_STATUS)), CALL_SENDING);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(findOfMail, readFound)).find(CALL_SENDING);
        // The one that is still valid if there is one, with the addresses the server turned down
        Optional<StalwartSubmission> submission = selectSubmission(answer);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_FOUND, emailId, submission.isPresent());
        return submission;
    }

    /**
     * Cancels a sending. One that is canceled already stays so.
     *
     * @param accessToken  the signed-in user's own access token
     * @param accountId    the user's own mailbox
     * @param submissionId the sending
     * @return whether it is canceled; a mail that has left cannot be called back
     */
    public boolean cancelSending(String accessToken, String accountId, String submissionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELING, submissionId, accountId);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(
                new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                        FIELD_UPDATE, Map.of(submissionId, Map.of(FIELD_UNDO_STATUS, VALUE_CANCELED))), CALL_SENDING)))
                .find(CALL_SENDING);
        // Only a confirmed cancel counts: the user must not believe a mail is back that went out
        boolean isCanceled = answer.path(FIELD_UPDATED).has(submissionId);
        if (!isCanceled) {
            // The server refuses a second cancel, which follows when the user's first try got stuck after it
            JsonNode sending = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(
                    new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_GET, Map.of(FIELD_ACCOUNT_ID, accountId,
                            FIELD_IDS, List.of(submissionId), FIELD_PROPERTIES, List.of(FIELD_ID, FIELD_UNDO_STATUS)), CALL_SENDING)))
                    .find(CALL_SENDING);
            isCanceled = VALUE_CANCELED.equals(sending.path(FIELD_LIST).path(0).path(FIELD_UNDO_STATUS).asString(""));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELED, submissionId, isCanceled);
        return isCanceled;
    }

    private List<StalwartIdentity> selectIdentities(JsonNode answer) {
        List<StalwartIdentity> identities = new ArrayList<>();
        for (JsonNode identity : answer.path(FIELD_LIST)) {
            identities.add(answerReader.read(identity, StalwartIdentity.class));
        }
        return identities;
    }

    private Optional<StalwartEmail> selectEmail(JsonNode answer, String messageId) {
        for (JsonNode found : answer.path(FIELD_LIST)) {
            StalwartEmail email = answerReader.read(found, StalwartEmail.class);
            if (email.messageId().contains(messageId)) {
                return Optional.of(email);
            }
        }
        return Optional.empty();
    }

    private Optional<StalwartSubmission> selectSubmission(JsonNode answer) {
        Optional<StalwartSubmission> canceled = Optional.empty();
        for (JsonNode submission : answer.path(FIELD_LIST)) {
            List<String> refused = new ArrayList<>();
            for (Map.Entry<String, JsonNode> recipient : submission.path(FIELD_DELIVERY_STATUS).properties()) {
                if (VALUE_NO.equals(recipient.getValue().path(FIELD_DELIVERED).asString(""))) {
                    refused.add(recipient.getKey());
                }
            }
            boolean isCanceled = VALUE_CANCELED.equals(submission.path(FIELD_UNDO_STATUS).asString(""));
            Optional<StalwartSubmission> found = Optional.of(new StalwartSubmission(
                    submission.path(FIELD_ID).asString(""), isCanceled, refused));
            if (!isCanceled) {
                return found;
            }
            canceled = found;
        }
        return canceled;
    }

    private StalwartMethodCall buildCreation(String accountId, StalwartNewEmail email) {
        return new StalwartMethodCall(METHOD_EMAIL_SET, Map.of(FIELD_ACCOUNT_ID, accountId, FIELD_CREATE, Map.of(CALL_MAIL, email)),
                CALL_MAIL);
    }

    private Map<String, Object> buildEnvelope(StalwartNewEmail email, StalwartIdentity identity, int holdSeconds) {
        List<Map<String, Object>> recipients = new ArrayList<>();
        for (StalwartEmailAddress recipient : email.to()) {
            recipients.add(Map.of(FIELD_EMAIL, recipient.email()));
        }
        return Map.of(FIELD_MAIL_FROM, Map.of(FIELD_EMAIL, identity.email(),
                        FIELD_PARAMETERS, Map.of(FIELD_HOLD_FOR, String.valueOf(holdSeconds))),
                FIELD_RCPT_TO, recipients);
    }

    private Map<String, Object> buildSentPatch(String sentFolderId) {
        Map<String, Object> patch = new HashMap<>();
        patch.put(FIELD_MAILBOX_IDS, Map.of(sentFolderId, true));
        patch.put(FIELD_KEYWORD_DRAFT, null);
        return patch;
    }

    private void ensureCreated(String accountId, JsonNode answer) {
        if (!answer.path(FIELD_CREATED).path(CALL_MAIL).path(FIELD_ID).asString("").isEmpty()) {
            return;
        }
        JsonNode refusal = answer.path(FIELD_NOT_CREATED).path(CALL_MAIL);
        // Only the server knows how large the files are together: the request names them by their ids
        for (JsonNode property : refusal.path(FIELD_PROPERTIES)) {
            if (FIELD_ATTACHMENTS.equals(property.asString(""))) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ATTACHMENTS_TOO_LARGE, accountId);
                throw new ValidationException(ExceptionDomainStalwartError.VAL_ATTACHMENTS_TOO_LARGE);
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                refusal.path(FIELD_TYPE).asString(""));
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private String findSubmissionId(String accountId, JsonNode answer) {
        String submissionId = answer.path(FIELD_CREATED).path(CALL_SENDING).path(FIELD_ID).asString("");
        if (submissionId.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path(FIELD_NOT_CREATED).path(CALL_SENDING).path(FIELD_TYPE).asString(""));
            return null;
        }
        return submissionId;
    }
}
