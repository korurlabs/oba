package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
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
     * @throws ValidationException VAL_MAILBOX_FULL when the mailbox has no room for it
     * @throws StalwartOutcomeUnknownException when the server may have created it, but gave no usable answer
     * @throws BadGatewayException when the server refuses it for another reason
     */
    public String createEmail(String accessToken, String accountId, StalwartNewEmail email) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_CREATING, accountId);
        // Only the mail, no sending
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email)));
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
     * @param sentFolderId the folder it moves to
     * @param holdSeconds  how long the server keeps it back
     * @return the mail and its sending
     * @throws StalwartOutcomeUnknownException when nobody knows whether the server took the mail
     * @throws ValidationException VAL_MAILBOX_FULL when the mailbox has no room for it
     * @throws BadGatewayException when the server was not reached or cannot create the mail
     */
    public StalwartSentEmail sendEmail(String accessToken, String accountId, StalwartNewEmail email,
                                       StalwartIdentity identity, String sentFolderId, int holdSeconds) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENDING, accountId);
        // Who sends it to whom, and how long it is held
        Map<String, Object> envelope = buildEnvelope(email, identity, holdSeconds);
        // Create the mail and hand it over in one request, so neither happens without the other being tried
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email), buildSending(accountId, identity, envelope, sentFolderId)));
        // The mail exists from here on, also when the server refuses to send it
        String emailId = readCreatedId(accountId, answers.find(CALL_MAIL));
        // Its sending, or why there is none
        StalwartSentEmail sent = readSending(accountId, emailId, answers.find(CALL_SENDING));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENT, emailId, sent.submissionId());
        return sent;
    }

    private List<StalwartIdentity> selectIdentities(JsonNode answer) {
        List<StalwartIdentity> identities = new ArrayList<>();
        // In the order of the server, which names the user's own address first
        for (JsonNode identity : answer.path(FIELD_LIST)) {
            identities.add(answerReader.read(identity, StalwartIdentity.class));
        }
        return identities;
    }

    private StalwartMethodCall buildCreation(String accountId, StalwartNewEmail email) {
        return new StalwartMethodCall(METHOD_EMAIL_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_CREATE, Map.of(CALL_MAIL, email)), CALL_MAIL);
    }

    private StalwartMethodCall buildSending(String accountId, StalwartIdentity identity, Map<String, Object> envelope,
                                            String sentFolderId) {
        // Once the server takes the sending, the mail is no draft any more and moves to Sent; null takes a mark away
        Map<String, Object> sentPatch = new HashMap<>();
        sentPatch.put(FIELD_MAILBOX_IDS, Map.of(sentFolderId, true));
        sentPatch.put(FIELD_KEYWORD_DRAFT, null);
        return new StalwartMethodCall(METHOD_EMAIL_SUBMISSION_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_CREATE, Map.of(CALL_SENDING, Map.of(FIELD_IDENTITY_ID, identity.id(),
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
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, type);
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private StalwartSentEmail readSending(String accountId, String emailId, JsonNode answer) {
        String submissionId = answer.path(FIELD_CREATED).path(CALL_SENDING).path(FIELD_ID).asString("");
        // With an id the server took the mail
        if (!submissionId.isEmpty()) {
            return new StalwartSentEmail(emailId, submissionId, "");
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
