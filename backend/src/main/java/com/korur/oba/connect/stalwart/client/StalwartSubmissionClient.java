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
import com.korur.oba.connect.stalwart.dto.StalwartMailboxState;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartRecentEmails;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSubmission;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.exception.StalwartStateChangedException;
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
        // Ask for every address, the user's own and those of their groups
        StalwartMethodCall readIdentities = new StalwartMethodCall(METHOD_IDENTITY_GET,
                Map.of(FIELD_ACCOUNT_ID, accountId), CALL_IDENTITIES);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(readIdentities));
        // The answer as Oba reads it
        List<StalwartIdentity> identities = selectIdentities(answers.find(CALL_IDENTITIES));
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
     * @throws ValidationException VAL_ATTACHMENTS_TOO_LARGE when its files are too large together, VAL_FILE_GONE when
     *                             the server no longer has one of them, VAL_MAILBOX_FULL when the mailbox has no room
     * @throws StalwartOutcomeUnknownException when the server may have created it, but gave no usable answer
     * @throws BadGatewayException when the server refuses it for another reason
     */
    public String createEmail(String accessToken, String accountId, StalwartNewEmail email) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_CREATING, accountId);
        // Only the mail, no sending
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email, Optional.empty())));
        // The id the server gave it
        String emailId = readCreatedId(accountId, answers.find(CALL_MAIL));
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
     * @param state        the state of the mailbox when the caller made sure that the mail was not sent before
     * @param sentFolderId the folder it moves to
     * @param holdSeconds  how long the server keeps it back
     * @return the mail and its sending
     * @throws StalwartStateChangedException when the mailbox changed since, so nothing was sent
     * @throws StalwartOutcomeUnknownException when nobody knows whether the server took the mail
     * @throws ValidationException VAL_ATTACHMENTS_TOO_LARGE, VAL_FILE_GONE or VAL_MAILBOX_FULL as for a draft
     * @throws BadGatewayException when the server was not reached or cannot create the mail
     */
    public StalwartSentEmail sendEmail(String accessToken, String accountId, StalwartNewEmail email,
                                       StalwartIdentity identity, StalwartMailboxState state, String sentFolderId,
                                       int holdSeconds) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENDING, accountId);
        // Who sends it to whom, and how long it is held
        Map<String, Object> envelope = buildEnvelope(email, identity, holdSeconds);
        // Create the mail and hand it over in one request, so neither happens without the other being tried
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email, Optional.of(state.emails())),
                        buildSending(accountId, identity, envelope, state.sendings(), sentFolderId)));
        // Of two requests with the same mail the server takes the first and refuses the later one
        ensureUnchanged(accountId, answers);
        // The mail exists from here on, also when the server refuses to send it
        String emailId = readCreatedId(accountId, answers.find(CALL_MAIL));
        // Its sending, or why there is none
        StalwartSentEmail sent = readSending(accountId, emailId, answers.find(CALL_SENDING));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENT, emailId, sent.submissionId());
        return sent;
    }

    /**
     * Finds a mail that was created before, by the id it carries to its recipients. Only the latest mails are looked
     * through: this is for a request that is sent a second time, and the server's own search knows a new mail late.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the user's own mailbox
     * @param folderIds   the folders to look in
     * @param messageId   the id the mail carries
     * @return its copies, none when it is not among the latest, and the state the mailbox was in before the look
     */
    public StalwartRecentEmails findRecentEmails(String accessToken, String accountId, List<String> folderIds,
                                                 String messageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_FINDING, accountId);
        // The states come first, so a mail that arrives during the look counts as a change
        StalwartMethodCall readMailState = buildReadState(METHOD_EMAIL_GET, accountId, CALL_MAIL_STATE);
        // Mails and sendings each have a state of their own
        StalwartMethodCall readSendingState = buildReadState(METHOD_EMAIL_SUBMISSION_GET, accountId,
                CALL_SENDING_STATE);
        // The latest mails of these folders, and in the same request which ids they carry
        StalwartMethodCall findLatest = new StalwartMethodCall(METHOD_EMAIL_QUERY, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_FILTER, Map.of(FIELD_OPERATOR, VALUE_OR, FIELD_CONDITIONS, buildFolderFilters(folderIds)),
                FIELD_SORT, List.of(Map.of(FIELD_PROPERTY, FIELD_RECEIVED_AT, FIELD_IS_ASCENDING, false)),
                FIELD_LIMIT, StalwartMailConstant.RECENT_LIMIT), CALL_LATEST);
        // What it reads of each, without any text
        StalwartMethodCall readFound = buildReadFound(METHOD_EMAIL_GET, METHOD_EMAIL_QUERY, CALL_LATEST, accountId,
                StalwartMailConstant.IDENTITY_PROPERTIES, CALL_MAIL);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(readMailState, readSendingState, findLatest, readFound));
        // What the next change has to name
        StalwartMailboxState state = new StalwartMailboxState(readState(accountId, answers.find(CALL_MAIL_STATE)),
                readState(accountId, answers.find(CALL_SENDING_STATE)));
        // A copy that was not sent can lie beside the one that was, so all of them count
        List<StalwartEmail> emails = selectEmails(answers.find(CALL_MAIL), messageId);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_FOUND, accountId, emails.size());
        return new StalwartRecentEmails(emails, state);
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
        // Every sending of this mail, and in the same request what became of each
        StalwartMethodCall findOfMail = new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_QUERY, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_FILTER, Map.of(FIELD_EMAIL_IDS, List.of(emailId))), CALL_FOUND);
        // What became of each, also for every recipient
        StalwartMethodCall readFound = buildReadFound(METHOD_EMAIL_SUBMISSION_GET, METHOD_EMAIL_SUBMISSION_QUERY,
                CALL_FOUND, accountId, List.of(FIELD_ID, FIELD_UNDO_STATUS, FIELD_DELIVERY_STATUS), CALL_SENDING);
        // One request with the user's own token
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(findOfMail, readFound));
        // The one that is still valid if there is one, with the addresses the server turned down
        Optional<StalwartSubmission> submission = selectSubmission(answers.find(CALL_SENDING));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_FOUND, emailId, submission.isPresent());
        return submission;
    }

    /**
     * Cancels a sending. One that is canceled already stays so.
     *
     * @param accessToken  the signed-in user's own access token
     * @param accountId    the user's own mailbox
     * @param submissionId the sending
     * @return whether it is canceled; a mail that has left, or a sending the server does not know any more, cannot be
     * @throws BadGatewayException when the server refuses it although the mail has not left
     */
    public boolean cancelSending(String accessToken, String accountId, String submissionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELING, submissionId, accountId);
        // Only a confirmed cancel counts: the user must not believe a mail is back that went out
        boolean isCanceled = cancel(accessToken, accountId, submissionId);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELED, submissionId, isCanceled);
        return isCanceled;
    }

    private boolean cancel(String accessToken, String accountId, String submissionId) {
        StalwartMethodCall cancel = new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_SET, Map.of(
                FIELD_ACCOUNT_ID, accountId,
                FIELD_UPDATE, Map.of(submissionId, Map.of(FIELD_UNDO_STATUS, VALUE_CANCELED))), CALL_SENDING);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(cancel))
                .find(CALL_SENDING);
        // The server confirms the cancel by naming the sending
        if (answer.path(FIELD_UPDATED).has(submissionId)) {
            return true;
        }
        String reason = answer.path(FIELD_NOT_UPDATED).path(submissionId).path(FIELD_TYPE).asString("");
        // It refuses a second cancel, which follows when the user's first try got stuck after it
        StalwartMethodCall read = new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_GET, Map.of(
                FIELD_ACCOUNT_ID, accountId, FIELD_IDS, List.of(submissionId),
                FIELD_PROPERTIES, List.of(FIELD_ID, FIELD_UNDO_STATUS)), CALL_SENDING);
        JsonNode sending = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(read))
                .find(CALL_SENDING).path(FIELD_LIST).path(0);
        String status = sending.path(FIELD_UNDO_STATUS).asString("");
        // It is still held and will go out, so saying that it was too late would be wrong
        if (VALUE_PENDING.equals(status)) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, reason);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, reason);
        return VALUE_CANCELED.equals(status);
    }

    private List<StalwartIdentity> selectIdentities(JsonNode answer) {
        List<StalwartIdentity> identities = new ArrayList<>();
        // In the order of the server, which names the user's own address first
        for (JsonNode identity : answer.path(FIELD_LIST)) {
            identities.add(answerReader.read(identity, StalwartIdentity.class));
        }
        return identities;
    }

    private List<Map<String, Object>> buildFolderFilters(List<String> folderIds) {
        List<Map<String, Object>> folders = new ArrayList<>();
        // JMAP takes one folder per condition
        for (String folderId : folderIds) {
            folders.add(Map.of(FIELD_IN_MAILBOX, folderId));
        }
        return folders;
    }

    private StalwartMethodCall buildReadFound(String method, String queryMethod, String queryCall, String accountId,
                                              List<String> properties, String callId) {
        return new StalwartMethodCall(method, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IDS_FOUND_BY, Map.of(FIELD_RESULT_OF, queryCall, FIELD_NAME, queryMethod,
                        FIELD_PATH, VALUE_PATH_IDS),
                FIELD_PROPERTIES, properties), callId);
    }

    private List<StalwartEmail> selectEmails(JsonNode answer, String messageId) {
        List<StalwartEmail> emails = new ArrayList<>();
        // Newest first, as the server sorted them
        for (JsonNode found : answer.path(FIELD_LIST)) {
            StalwartEmail email = answerReader.read(found, StalwartEmail.class);
            // A mail may carry more than one id
            if (email.messageId().contains(messageId)) {
                emails.add(email);
            }
        }
        return emails;
    }

    private Optional<StalwartSubmission> selectSubmission(JsonNode answer) {
        Optional<StalwartSubmission> canceled = Optional.empty();
        // A mail that was called back can have been sent again
        for (JsonNode submission : answer.path(FIELD_LIST)) {
            List<String> refused = new ArrayList<>();
            // The server says for each recipient what became of the mail
            for (Map.Entry<String, JsonNode> recipient : submission.path(FIELD_DELIVERY_STATUS).properties()) {
                // Anything but a clear no may still arrive
                if (VALUE_NO.equals(recipient.getValue().path(FIELD_DELIVERED).asString(""))) {
                    refused.add(recipient.getKey());
                }
            }
            boolean isCanceled = VALUE_CANCELED.equals(submission.path(FIELD_UNDO_STATUS).asString(""));
            Optional<StalwartSubmission> found = Optional.of(new StalwartSubmission(
                    submission.path(FIELD_ID).asString(""), isCanceled, refused));
            // The one that is not canceled decides
            if (!isCanceled) {
                return found;
            }
            canceled = found;
        }
        return canceled;
    }

    private StalwartMethodCall buildReadState(String method, String accountId, String callId) {
        // No ids: only the state is wanted, which every such answer names
        return new StalwartMethodCall(method, Map.of(FIELD_ACCOUNT_ID, accountId, FIELD_IDS, List.of()), callId);
    }

    private String readState(String accountId, JsonNode answer) {
        String state = answer.path(FIELD_STATE).asString("");
        // Without it the server could not refuse a mail that was sent meanwhile
        if (state.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATE_MISSING, accountId);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return state;
    }

    private StalwartMethodCall buildCreation(String accountId, StalwartNewEmail email, Optional<String> state) {
        Map<String, Object> arguments = new HashMap<>();
        arguments.put(FIELD_ACCOUNT_ID, accountId);
        arguments.put(FIELD_CREATE, Map.of(CALL_MAIL, email));
        // A draft may be written whatever else happens in the mailbox
        if (state.isPresent()) {
            arguments.put(FIELD_IF_IN_STATE, state.get());
        }
        return new StalwartMethodCall(METHOD_EMAIL_SET, arguments, CALL_MAIL);
    }

    private void ensureUnchanged(String accountId, StalwartMethodAnswers answers) {
        JsonNode creation = answers.find(CALL_MAIL);
        String creationError = creation.path(FIELD_TYPE).asString("");
        String sendingError = answers.find(CALL_SENDING).path(FIELD_TYPE).asString("");
        // Neither the mail nor its sending was made
        if (StalwartConstant.STATE_CHANGED_ERROR.equals(creationError)) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, MAIL_NOT_SENT, accountId);
            throw new StalwartStateChangedException(List.of());
        }
        // The mail was made, and another one was sent just before it
        if (StalwartConstant.STATE_CHANGED_ERROR.equals(sendingError)) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, MAIL_NOT_SENT, accountId);
            throw new StalwartStateChangedException(List.of(readCreatedId(accountId, creation)));
        }
    }

    private StalwartMethodCall buildSending(String accountId, StalwartIdentity identity, Map<String, Object> envelope,
                                            String state, String sentFolderId) {
        // Once the server takes the sending, the mail is no draft any more and moves to Sent; null takes a mark away
        Map<String, Object> sentPatch = new HashMap<>();
        sentPatch.put(FIELD_MAILBOX_IDS, Map.of(sentFolderId, true));
        sentPatch.put(FIELD_KEYWORD_DRAFT, null);
        return new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_IF_IN_STATE, state, FIELD_CREATE, Map.of(CALL_SENDING, Map.of(FIELD_IDENTITY_ID, identity.id(),
                        FIELD_EMAIL_ID, VALUE_CREATED_HERE + CALL_MAIL, FIELD_ENVELOPE, envelope)),
                FIELD_ON_SUCCESS_UPDATE_EMAIL, Map.of(VALUE_CREATED_HERE + CALL_SENDING, sentPatch)), CALL_SENDING);
    }

    private Map<String, Object> buildEnvelope(StalwartNewEmail email, StalwartIdentity identity, int holdSeconds) {
        List<Map<String, Object>> recipients = new ArrayList<>();
        // The envelope decides who gets the mail, whatever its text says
        for (StalwartEmailAddress recipient : email.to()) {
            recipients.add(Map.of(FIELD_EMAIL, recipient.email()));
        }
        return Map.of(FIELD_MAIL_FROM, Map.of(FIELD_EMAIL, identity.email(),
                        FIELD_PARAMETERS, Map.of(FIELD_HOLD_FOR, String.valueOf(holdSeconds))),
                FIELD_RCPT_TO, recipients);
    }

    private String readCreatedId(String accountId, JsonNode answer) {
        String emailId = answer.path(FIELD_CREATED).path(CALL_MAIL).path(FIELD_ID).asString("");
        // With an id the mail is there
        if (!emailId.isEmpty()) {
            return emailId;
        }
        JsonNode refusal = answer.path(FIELD_NOT_CREATED).path(CALL_MAIL);
        // Only a refusal says that there is no mail; without one it may be there, and even be sent
        if (refusal.isMissingNode()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CREATION_UNCLEAR, accountId);
            throw new StalwartOutcomeUnknownException();
        }
        String type = refusal.path(FIELD_TYPE).asString("");
        // Trying again does not help in a full mailbox, so the user is told what does
        if (VALUE_OVER_QUOTA.equals(type)) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, type);
            throw new ValidationException(ExceptionDomainStalwartError.VAL_MAILBOX_FULL);
        }
        // The server drops an uploaded file that no mail used in time
        if (VALUE_BLOB_NOT_FOUND.equals(type)) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, type);
            throw new ValidationException(ExceptionDomainStalwartError.VAL_FILE_GONE);
        }
        // Otherwise the server names what it did not accept of the mail
        for (JsonNode property : refusal.path(FIELD_PROPERTIES)) {
            // Only the server knows how large the files are together: the request names them by their ids
            if (FIELD_ATTACHMENTS.equals(property.asString(""))) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ATTACHMENTS_TOO_LARGE, accountId);
                throw new ValidationException(ExceptionDomainStalwartError.VAL_ATTACHMENTS_TOO_LARGE);
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, type);
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private StalwartSentEmail readSending(String accountId, String emailId, JsonNode answer) {
        String submissionId = answer.path(FIELD_CREATED).path(CALL_SENDING).path(FIELD_ID).asString("");
        // With an id the server took the mail
        if (!submissionId.isEmpty()) {
            return new StalwartSentEmail(emailId, submissionId, null);
        }
        JsonNode refusal = answer.path(FIELD_NOT_CREATED).path(CALL_SENDING);
        // Only a refusal says that the mail was not sent; without one nobody knows
        if (refusal.isMissingNode()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, SENDING_UNCLEAR, accountId);
            throw new StalwartOutcomeUnknownException();
        }
        // The mail is there but is not sent, so the caller tells the user why and removes it
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                refusal.path(FIELD_TYPE).asString(""));
        return new StalwartSentEmail(emailId, null, refusal.path(FIELD_DESCRIPTION).asString(""));
    }
}
