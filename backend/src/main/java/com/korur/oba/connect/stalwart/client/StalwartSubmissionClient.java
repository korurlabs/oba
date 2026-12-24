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
    private static final String CREATED = "created";
    private static final String NEW_MAIL = "mail";
    private static final String ATTACHMENTS = "attachments";
    private static final String NEW_SENDING = "sending";
    private static final String UNDO_STATUS = "undoStatus";
    private static final String CANCELED = "canceled";
    private static final String DELIVERY_STATUS = "deliveryStatus";
    private static final String NOT_DELIVERED = "no";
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
     * @throws ValidationException VAL_ATTACHMENTS_TOO_LARGE when its files are too large together
     * @throws BadGatewayException when the server refuses it
     */
    public String createEmail(String accessToken, String accountId, StalwartNewEmail email) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_CREATING, accountId);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(buildCreation(accountId, email))).find(NEW_MAIL);
        ensureCreated(accountId, answer);
        String emailId = answer.path(CREATED).path(NEW_MAIL).path("id").asString("");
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
        ensureCreated(accountId, answers.find(NEW_MAIL));
        String emailId = answers.find(NEW_MAIL).path(CREATED).path(NEW_MAIL).path("id").asString("");
        String submissionId = findSubmissionId(accountId, answers.find(NEW_SENDING));
        String refusal = null;
        if (submissionId == null) {
            refusal = answers.find(NEW_SENDING).path("notCreated").path(NEW_SENDING).path("description").asString("");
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
            folders.add(Map.of("inMailbox", folderId));
        }
        StalwartMethodCall findLatest = new StalwartMethodCall("Email/query", Map.of(ACCOUNT_ID, accountId,
                "filter", Map.of("operator", "OR", "conditions", folders),
                "sort", List.of(Map.of("property", "receivedAt", "isAscending", false)),
                "limit", StalwartMailConstant.RECENT_LIMIT), "latest");
        StalwartMethodCall readFound = new StalwartMethodCall("Email/get", Map.of(ACCOUNT_ID, accountId,
                "#ids", Map.of("resultOf", "latest", "name", "Email/query", "path", "/ids"),
                "properties", StalwartMailConstant.IDENTITY_PROPERTIES), NEW_MAIL);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_MAIL, List.of(findLatest, readFound))
                .find(NEW_MAIL);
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
        StalwartMethodCall findOfMail = new StalwartMethodCall("EmailSubmission/query", Map.of(ACCOUNT_ID, accountId,
                "filter", Map.of("emailIds", List.of(emailId))), "found");
        StalwartMethodCall readFound = new StalwartMethodCall("EmailSubmission/get", Map.of(ACCOUNT_ID, accountId,
                "#ids", Map.of("resultOf", "found", "name", "EmailSubmission/query", "path", "/ids"),
                "properties", List.of("id", UNDO_STATUS, DELIVERY_STATUS)), NEW_SENDING);
        JsonNode answer = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION,
                List.of(findOfMail, readFound)).find(NEW_SENDING);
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
                new StalwartMethodCall("EmailSubmission/set", Map.of(ACCOUNT_ID, accountId,
                        "update", Map.of(submissionId, Map.of(UNDO_STATUS, CANCELED))), NEW_SENDING)))
                .find(NEW_SENDING);
        // Only a confirmed cancel counts: the user must not believe a mail is back that went out
        boolean isCanceled = answer.path("updated").has(submissionId);
        if (!isCanceled) {
            // The server refuses a second cancel, which follows when the user's first try got stuck after it
            JsonNode sending = jmapClient.call(accessToken, StalwartConstant.USING_SUBMISSION, List.of(
                    new StalwartMethodCall("EmailSubmission/get", Map.of(ACCOUNT_ID, accountId,
                            "ids", List.of(submissionId), "properties", List.of("id", UNDO_STATUS)), NEW_SENDING)))
                    .find(NEW_SENDING);
            isCanceled = CANCELED.equals(sending.path("list").path(0).path(UNDO_STATUS).asString(""));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SENDING_CANCELED, submissionId, isCanceled);
        return isCanceled;
    }

    private List<StalwartIdentity> selectIdentities(JsonNode answer) {
        List<StalwartIdentity> identities = new ArrayList<>();
        for (JsonNode identity : answer.path("list")) {
            identities.add(objectMapper.treeToValue(identity, StalwartIdentity.class));
        }
        return identities;
    }

    private Optional<StalwartEmail> selectEmail(JsonNode answer, String messageId) {
        for (JsonNode found : answer.path("list")) {
            StalwartEmail email = objectMapper.treeToValue(found, StalwartEmail.class);
            if (email.messageId().contains(messageId)) {
                return Optional.of(email);
            }
        }
        return Optional.empty();
    }

    private Optional<StalwartSubmission> selectSubmission(JsonNode answer) {
        Optional<StalwartSubmission> canceled = Optional.empty();
        for (JsonNode submission : answer.path("list")) {
            List<String> refused = new ArrayList<>();
            for (Map.Entry<String, JsonNode> recipient : submission.path(DELIVERY_STATUS).properties()) {
                if (NOT_DELIVERED.equals(recipient.getValue().path("delivered").asString(""))) {
                    refused.add(recipient.getKey());
                }
            }
            boolean isCanceled = CANCELED.equals(submission.path(UNDO_STATUS).asString(""));
            Optional<StalwartSubmission> found = Optional.of(new StalwartSubmission(
                    submission.path("id").asString(""), isCanceled, refused));
            if (!isCanceled) {
                return found;
            }
            canceled = found;
        }
        return canceled;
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

    private void ensureCreated(String accountId, JsonNode answer) {
        if (!answer.path(CREATED).path(NEW_MAIL).path("id").asString("").isEmpty()) {
            return;
        }
        JsonNode refusal = answer.path("notCreated").path(NEW_MAIL);
        // Only the server knows how large the files are together: the request names them by their ids
        for (JsonNode property : refusal.path("properties")) {
            if (ATTACHMENTS.equals(property.asString(""))) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ATTACHMENTS_TOO_LARGE, accountId);
                throw new ValidationException(ExceptionDomainStalwartError.VAL_ATTACHMENTS_TOO_LARGE);
            }
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                refusal.path("type").asString(""));
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private String findSubmissionId(String accountId, JsonNode answer) {
        String submissionId = answer.path(CREATED).path(NEW_SENDING).path("id").asString("");
        if (submissionId.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path("notCreated").path(NEW_SENDING).path("type").asString(""));
            return null;
        }
        return submissionId;
    }
}
