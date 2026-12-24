package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.client.StalwartMailWriteClientLogConstant.*;

/**
 * Changes mail on the Stalwart server with the JMAP mail methods. Every method takes the signed-in user's own token
 * and the mailbox to work in. Nothing here deletes a mail for good: the server cannot bring such a mail back.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartMailWriteClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartMailWriteClient.class);

    private static final String ACCOUNT_ID = "accountId";
    private static final String CHANGE = "change";
    private static final String NEW_FOLDER = "folder";

    private final StalwartJmapClient jmapClient;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param jmapClient     sends the methods
     * @param loggingService the logging service
     */
    public StalwartMailWriteClient(StalwartJmapClient jmapClient, LoggingService loggingService) {
        this.jmapClient = jmapClient;
        this.loggingService = loggingService;
    }

    /**
     * Changes the folders or the marks of a mail.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param emailId     the mail
     * @param changes     the JMAP patch
     * @return whether the mailbox has the mail
     * @throws BadGatewayException when the server refuses the change
     */
    public boolean updateEmail(String accessToken, String accountId, String emailId, Map<String, Object> changes) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_UPDATING, emailId, accountId);
        // Send the change
        JsonNode answer = change(accessToken, "Email/set", Map.of(ACCOUNT_ID, accountId,
                "update", Map.of(emailId, changes)));
        // A mail that is gone is an answer, any other refusal is a failure
        boolean isFound = isFound(accountId, answer.path("notUpdated").path(emailId));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_UPDATED, emailId, isFound);
        return isFound;
    }

    /**
     * Creates a folder with a role, which a new mailbox has only for some roles.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param role        the JMAP role
     * @param name        the name other mail programs show
     * @return the folder's id
     * @throws BadGatewayException when the server refuses it
     */
    public String createFolder(String accessToken, String accountId, String role, String name) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDER_CREATING, role, accountId);
        JsonNode answer = change(accessToken, "Mailbox/set", Map.of(ACCOUNT_ID, accountId,
                "create", Map.of(NEW_FOLDER, Map.of("name", name, "role", role))));
        String folderId = readCreatedId(accountId, answer, NEW_FOLDER);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDER_CREATED, role, accountId);
        return folderId;
    }

    private JsonNode change(String accessToken, String method, Map<String, Object> arguments) {
        return jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(new StalwartMethodCall(method, arguments, CHANGE))).find(CHANGE);
    }

    private boolean isFound(String accountId, JsonNode refusal) {
        if (refusal.isMissingNode()) {
            return true;
        }
        if ("notFound".equals(refusal.path("type").asString(""))) {
            return false;
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, refusal.path("type").asString(""));
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private String readCreatedId(String accountId, JsonNode answer, String creationId) {
        String id = answer.path("created").path(creationId).path("id").asString("");
        if (id.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path("notCreated").path(creationId).path("type").asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return id;
    }
}
