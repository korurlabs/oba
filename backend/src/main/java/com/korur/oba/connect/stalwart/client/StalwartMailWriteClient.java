package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartNewFolder;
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
     * @return whether the mailbox has the mail and the folders it should go to
     * @throws BadGatewayException when the server refuses the change, or does not say that it made it
     */
    public boolean updateEmail(String accessToken, String accountId, String emailId, Map<String, Object> changes) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, MAIL_UPDATING, emailId, accountId);
        // Send the change
        JsonNode answer = change(accessToken, METHOD_EMAIL_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_UPDATE, Map.of(emailId, changes)));
        // A mail or a folder that is gone is an answer, any other refusal is a failure
        boolean isFound = isFound(accountId, emailId, answer);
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
     * @return the new folder, or what the server has in its place
     * @throws BadGatewayException when the server refuses it for another reason, or does not say that it made it
     */
    public StalwartNewFolder createFolder(String accessToken, String accountId, String role, String name) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDER_CREATING, role, accountId);
        // Ask for the folder under a name of this request
        JsonNode answer = change(accessToken, METHOD_MAILBOX_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_CREATE, Map.of(CALL_FOLDER, Map.of(FIELD_NAME, name, FIELD_ROLE, role))));
        // The server answers under the same name, with the id it gave the folder or with what stands in the way
        StalwartNewFolder folder = readNewFolder(accountId, answer);
        // Without an id nothing was created, and the caller looks for the folder that is there
        logNewFolder(role, accountId, folder);
        return folder;
    }

    /**
     * Gives a folder that has no role one.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param folderId    the folder
     * @param role        the JMAP role
     * @throws BadGatewayException when the server refuses it, or does not say that it did it
     */
    public void assignRole(String accessToken, String accountId, String folderId, String role) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ROLE_ASSIGNING, role, folderId, accountId);
        // Its name and its mails stay as they are
        JsonNode answer = change(accessToken, METHOD_MAILBOX_SET, Map.of(FIELD_ACCOUNT_ID, accountId,
                FIELD_UPDATE, Map.of(folderId, Map.of(FIELD_ROLE, role))));
        // Without the role the next mail would not find the folder either
        ensureUpdated(accountId, folderId, answer);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ROLE_ASSIGNED, role, folderId, accountId);
    }

    private JsonNode change(String accessToken, String method, Map<String, Object> arguments) {
        return jmapClient.call(accessToken, StalwartConstant.USING_MAIL,
                List.of(new StalwartMethodCall(method, arguments, CALL_CHANGE))).find(CALL_CHANGE);
    }

    private boolean isFound(String accountId, String emailId, JsonNode answer) {
        // The server names every mail it changed
        if (answer.path(FIELD_UPDATED).has(emailId)) {
            return true;
        }
        JsonNode refusal = answer.path(FIELD_NOT_UPDATED).path(emailId);
        // A mail that another program destroyed is told to the caller, who says so to the user
        if (VALUE_NOT_FOUND.equals(refusal.path(FIELD_TYPE).asString(""))) {
            return false;
        }
        // The same holds for a folder: the only one a change names is the one to put the mail in
        for (JsonNode property : refusal.path(FIELD_PROPERTIES)) {
            // The server names the folders as what it could not accept
            if (FIELD_MAILBOX_IDS.equals(property.asString(""))) {
                return false;
            }
        }
        // Another refusal, or an answer that does not name the mail at all
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                refusal.path(FIELD_TYPE).asString(""));
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private StalwartNewFolder readNewFolder(String accountId, JsonNode answer) {
        String folderId = answer.path(FIELD_CREATED).path(CALL_FOLDER).path(FIELD_ID).asString("");
        // With an id the folder is there
        if (!folderId.isEmpty()) {
            return new StalwartNewFolder(folderId, null);
        }
        JsonNode refusal = answer.path(FIELD_NOT_CREATED).path(CALL_FOLDER);
        String type = refusal.path(FIELD_TYPE).asString("");
        // A folder of the same name is in the way, which the user or another mail program made
        if (VALUE_ALREADY_EXISTS.equals(type)) {
            return new StalwartNewFolder(null, refusal.path(FIELD_EXISTING_ID).asString(null));
        }
        // Another request gave a folder the role first
        if (VALUE_INVALID_PROPERTIES.equals(type)) {
            return new StalwartNewFolder(null, null);
        }
        // Another refusal, or an answer that does not name the folder at all
        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId, type);
        throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }

    private void logNewFolder(String role, String accountId, StalwartNewFolder folder) {
        // The name or the role is taken
        if (folder.folderId() == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDER_REFUSED, role, accountId, folder.sameNameId());
            return;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FOLDER_CREATED, role, accountId, folder.folderId());
    }

    private void ensureUpdated(String accountId, String folderId, JsonNode answer) {
        // The server names every folder it changed
        if (!answer.path(FIELD_UPDATED).has(folderId)) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, accountId,
                    answer.path(FIELD_NOT_UPDATED).path(folderId).path(FIELD_TYPE).asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
