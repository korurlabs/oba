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

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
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
        JsonNode answer = change(accessToken, METHOD_EMAIL_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_UPDATE, Map.of(emailId, changes)));
        // A mail that is gone is an answer, any other refusal is a failure
        boolean isFound = isFound(accountId, answer.path(FIELD_NOT_UPDATED).path(emailId));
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
        // Ask for the folder under a name of this request
        JsonNode answer = change(accessToken, METHOD_MAILBOX_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_CREATE, Map.of(CALL_FOLDER, Map.of(FIELD_NAME, name, FIELD_ROLE, role))));
        // The server answers under the same name, with the id it gave the folder
        String folderId = readCreatedId(accountId, answer, CALL_FOLDER);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDER_CREATED, role, accountId);
        return folderId;
    }

    private JsonNode change(String accessToken, String method, Map<String, Object> arguments) {
        return jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(new StalwartMethodCall(method, arguments, CALL_CHANGE))).find(CALL_CHANGE);
    }

    private boolean isFound(String accountId, JsonNode refusal) {
        // No refusal means that the server made the change
        if (refusal.isMissingNode()) {
            return true;
        }
        // A mail that another program destroyed is told to the caller, who says so to the user
        if (VALUE_NOT_FOUND.equals(refusal.path(FIELD_TYPE).asString(""))) {
            return false;
        }
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                refusal.path(FIELD_TYPE).asString(""));
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private String readCreatedId(String accountId, JsonNode answer, String creationId) {
        String id = answer.path(FIELD_CREATED).path(creationId).path(FIELD_ID).asString("");
        // Without an id the folder was not created, and a mail has no place to go
        if (id.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path(FIELD_NOT_CREATED).path(creationId).path(FIELD_TYPE).asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return id;
    }
}
