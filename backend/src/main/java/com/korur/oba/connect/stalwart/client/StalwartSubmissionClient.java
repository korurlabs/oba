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
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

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

    private static final String ACCOUNT_ID = "accountId";
    private static final String CREATE = "create";
    private static final String NEW_MAIL = "mail";
    private static final String NEW_SENDING = "sending";
    // How JMAP names something the same request creates.
    private static final String CREATED_BY_THIS_REQUEST = "#";

    private final StalwartJmapClient jmapClient;
    private final ObjectMapper objectMapper;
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
        this.objectMapper = objectMapper;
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
                new StalwartMethodCall("Identity/get", Map.of(ACCOUNT_ID, accountId), "identities")))
                .find("identities");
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
     * @throws BadGatewayException when the server refuses it
     */
    public String createEmail(String accessToken, String accountId, StalwartNewEmail email) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_CREATING, accountId);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email))).find(NEW_MAIL);
        String emailId = readCreatedEmailId(accountId, answer);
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
     * @throws BadGatewayException when the server cannot create the mail
     */
    public StalwartSentEmail sendEmail(String accessToken, String accountId, StalwartNewEmail email,
                                       StalwartIdentity identity, String sentFolderId, int holdSeconds) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENDING, accountId);
        // Create the mail and hand it over in one request, so neither happens without the other being tried
        StalwartMethodCall send = new StalwartMethodCall("EmailSubmission/set", Map.of(ACCOUNT_ID, accountId,
                CREATE, Map.of(NEW_SENDING, Map.of(
                        "identityId", identity.id(),
                        "emailId", CREATED_BY_THIS_REQUEST + NEW_MAIL,
                        "envelope", buildEnvelope(email, identity, holdSeconds))),
                "onSuccessUpdateEmail", Map.of(CREATED_BY_THIS_REQUEST + NEW_SENDING, buildSentPatch(sentFolderId))),
                NEW_SENDING);
        StalwartMethodAnswers answers = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email), send));
        // The mail exists from here on, also when the server refuses to send it
        String emailId = readCreatedEmailId(accountId, answers.find(NEW_MAIL));
        String submissionId = findSubmissionId(accountId, answers.find(NEW_SENDING));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_SENT, emailId, submissionId);
        return new StalwartSentEmail(emailId, submissionId);
    }

    /**
     * Cancels a sending.
     *
     * @param accessToken  the signed-in user's own access token
     * @param accountId    the user's own mailbox
     * @param submissionId the sending
     * @return whether it was in time; a mail that has left cannot be called back
     */
    public boolean cancelSending(String accessToken, String accountId, String submissionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELING, submissionId, accountId);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(
                new StalwartMethodCall("EmailSubmission/set", Map.of(ACCOUNT_ID, accountId,
                        "update", Map.of(submissionId, Map.of("undoStatus", "canceled"))), NEW_SENDING)))
                .find(NEW_SENDING);
        // Only a confirmed cancel counts: the user must not believe a mail is back that went out
        boolean isInTime = answer.path("updated").has(submissionId);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELED, submissionId, isInTime);
        return isInTime;
    }

    private List<StalwartIdentity> selectIdentities(JsonNode answer) {
        List<StalwartIdentity> identities = new ArrayList<>();
        for (JsonNode identity : answer.path("list")) {
            identities.add(objectMapper.treeToValue(identity, StalwartIdentity.class));
        }
        return identities;
    }

    private StalwartMethodCall buildCreation(String accountId, StalwartNewEmail email) {
        return new StalwartMethodCall("Email/set", Map.of(ACCOUNT_ID, accountId, CREATE, Map.of(NEW_MAIL, email)),
                NEW_MAIL);
    }

    private Map<String, Object> buildEnvelope(StalwartNewEmail email, StalwartIdentity identity, int holdSeconds) {
        List<Map<String, Object>> recipients = new ArrayList<>();
        for (StalwartEmailAddress recipient : email.to()) {
            recipients.add(Map.of("email", recipient.email()));
        }
        return Map.of("mailFrom", Map.of("email", identity.email(),
                        "parameters", Map.of("HOLDFOR", String.valueOf(holdSeconds))),
                "rcptTo", recipients);
    }

    private Map<String, Object> buildSentPatch(String sentFolderId) {
        Map<String, Object> patch = new HashMap<>();
        patch.put("mailboxIds", Map.of(sentFolderId, true));
        patch.put("keywords/$draft", null);
        return patch;
    }

    private String readCreatedEmailId(String accountId, JsonNode answer) {
        String emailId = answer.path("created").path(NEW_MAIL).path("id").asString("");
        if (emailId.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path("notCreated").path(NEW_MAIL).path("type").asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return emailId;
    }

    private String findSubmissionId(String accountId, JsonNode answer) {
        String submissionId = answer.path("created").path(NEW_SENDING).path("id").asString("");
        if (submissionId.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path("notCreated").path(NEW_SENDING).path("type").asString(""));
            return null;
        }
        return submissionId;
    }
}
