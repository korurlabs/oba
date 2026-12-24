package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartManagementConstant.*;
import static com.korur.oba.connect.stalwart.constant.client.StalwartManagementClientLogConstant.*;

/**
 * Creates and blocks accounts on the Stalwart server with Oba's own management key.
 *
 * The key is for this class alone and is never used to read or send mail. It needs permission to see domains and to
 * see, create and change accounts; it must not be allowed to act as another user or to delete an account, so that
 * a mistake here can neither open nor lose a mailbox.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartManagementClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartManagementClient.class);

    private static final String CALL = "call";
    private static final String FOUND = "found";
    private static final String NEW_ACCOUNT = "account";
    private static final String NAME = "name";
    private static final String ADDRESS_TAKEN = "primaryKeyViolation";
    private static final String PERMISSIONS = "permissions";
    private static final String ENABLED_PERMISSIONS = "enabledPermissions";
    private static final String DISABLED_PERMISSIONS = "disabledPermissions";

    private final StalwartJmapClient jmapClient;
    private final StalwartProperties properties;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param jmapClient     sends the methods
     * @param properties     the mail server's settings, with the management key
     * @param loggingService the logging service
     */
    public StalwartManagementClient(StalwartJmapClient jmapClient, StalwartProperties properties,
                                    LoggingService loggingService) {
        this.jmapClient = jmapClient;
        this.properties = properties;
        this.loggingService = loggingService;
    }

    /**
     * Finds a mail domain.
     *
     * @param domain the domain name
     * @return the server's id of it
     * @throws BadGatewayException when the server does not have it
     */
    public String findDomainId(String domain) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DOMAIN_FINDING, domain);
        JsonNode domains = query("x:Domain", Map.of(NAME, domain));
        // The filter may match more than the exact name
        String domainId = selectByName(domains, domain).path("id").asString("");
        if (domainId.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, DOMAIN_MISSING, domain);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DOMAIN_FOUND, domain);
        return domainId;
    }

    /**
     * Finds the accounts of a person by their address. The server keeps an address with a capital letter as an
     * account of its own, so there can be more than one.
     *
     * @param domainId  the server's id of the domain
     * @param localPart the part of the address before the @, in lower case
     * @return the accounts in every spelling, the one in lower case first
     */
    public List<StalwartUserAccount> findAccounts(String domainId, String localPart) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_FINDING, domainId);
        List<StalwartUserAccount> accounts = new ArrayList<>();
        for (JsonNode account : query("x:Account", Map.of(NAME, localPart, "domainId", domainId))) {
            accounts.add(readAccount(account));
        }
        // Only the text filter takes no notice of capital letters; it finds other names too, and misses the shortest
        for (JsonNode account : query("x:Account", Map.of("text", localPart, "domainId", domainId))) {
            String name = account.path(NAME).asString("");
            if (name.equalsIgnoreCase(localPart) && !name.equals(localPart)) {
                accounts.add(readAccount(account));
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_FOUND, domainId, accounts.size());
        return accounts;
    }

    /**
     * Reads a person's account by the server's id, which stays the same when the address changes.
     *
     * @param accountId the server's id
     * @return the account, or empty when it is gone
     */
    public Optional<StalwartUserAccount> readAccount(String accountId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_READING, accountId);
        JsonNode accounts = call("x:Account/get", Map.of("ids", List.of(accountId))).path("list");
        if (accounts.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_GONE, accountId);
            return Optional.empty();
        }
        return Optional.of(readAccount(accounts.path(0)));
    }

    /**
     * Creates a person's account, open. It gets no password: the person signs in with Oba's own login only. When the
     * person signs in just before, the server has made a shut one at this address, which is then the answer.
     *
     * @param domainId    the server's id of the domain
     * @param localPart   the part of the address before the @
     * @param displayName the name others see
     * @return the account; a blocked one when it was there already
     * @throws BadGatewayException when the server refuses it, or something else than a person has the address
     */
    public StalwartUserAccount createAccount(String domainId, String localPart, String displayName) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_CREATING, domainId);
        JsonNode answer = call("x:Account/set", Map.of("create",
                Map.of(NEW_ACCOUNT, buildAccount(domainId, localPart, displayName))));
        String accountId = answer.path("created").path(NEW_ACCOUNT).path("id").asString("");
        JsonNode refusal = answer.path("notCreated").path(NEW_ACCOUNT);
        if (ADDRESS_TAKEN.equals(refusal.path("type").asString(""))) {
            return readOccupant(refusal.path("objectId").path("id").asString(""), domainId, localPart);
        }
        ensureAccepted(!accountId.isEmpty(), refusal);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_CREATED, accountId);
        return new StalwartUserAccount(accountId, localPart, true, false, false);
    }

    /**
     * Blocks a person's account or opens it again. A blocked account keeps its mail.
     *
     * @param account   the account
     * @param isBlocked whether to block it
     * @throws BadGatewayException when the server refuses it
     */
    public void changeAccess(StalwartUserAccount account, boolean isBlocked) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_BLOCKING, account.id(), isBlocked);
        JsonNode answer = call("x:Account/set", Map.of("update",
                Map.of(account.id(), buildAccessPatch(account, isBlocked))));
        ensureAccepted(answer.path("updated").has(account.id()), answer.path("notUpdated").path(account.id()));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_BLOCKED, account.id(), isBlocked);
    }

    private JsonNode query(String object, Map<String, Object> filter) {
        ensureConfigured();
        // Find the ids and read what they name in one request
        StalwartMethodCall find = new StalwartMethodCall(object + "/query", Map.of("filter", filter), FOUND);
        StalwartMethodCall read = new StalwartMethodCall(object + "/get", Map.of(
                "#ids", Map.of("resultOf", FOUND, NAME, object + "/query", "path", "/ids")), CALL);
        return jmapClient.call(properties.getManagementApiKey(), USING_MANAGEMENT, List.of(find, read)).find(CALL)
                .path("list");
    }

    private JsonNode call(String method, Map<String, Object> arguments) {
        ensureConfigured();
        return jmapClient.call(properties.getManagementApiKey(), USING_MANAGEMENT,
                List.of(new StalwartMethodCall(method, arguments, CALL))).find(CALL);
    }

    // An alias takes an address too, so the account must have it as its own
    private StalwartUserAccount readOccupant(String accountId, String domainId, String localPart) {
        JsonNode occupant = call("x:Account/get", Map.of("ids", List.of(accountId))).path("list").path(0);
        ensureAccepted(localPart.equals(occupant.path(NAME).asString(""))
                && domainId.equals(occupant.path("domainId").asString("")), occupant);
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_THERE_ALREADY, accountId);
        return readAccount(occupant);
    }

    private void ensureConfigured() {
        if (!properties.canManageAccounts()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NOT_CONFIGURED);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }

    private JsonNode selectByName(JsonNode objects, String name) {
        for (JsonNode object : objects) {
            if (name.equalsIgnoreCase(object.path(NAME).asString(""))) {
                return object;
            }
        }
        return objects.path("none");
    }

    private StalwartUserAccount readAccount(JsonNode account) {
        // A group or a resource with this address is not a person's to block or to open
        ensureAccepted(VARIANT_USER.equals(account.path(VARIANT).asString("")), account);
        JsonNode permissions = account.path(PERMISSIONS);
        boolean hasOwnPermissions = !VARIANT_INHERIT.equals(permissions.path(VARIANT).asString(VARIANT_INHERIT));
        // Nobody can sign in to it, whatever else it may do
        boolean isBlocked = !permissions.path(ENABLED_PERMISSIONS).path(SIGN_IN).asBoolean(false)
                || permissions.path(DISABLED_PERMISSIONS).path(SIGN_IN).asBoolean(false);
        return new StalwartUserAccount(account.path("id").asString(""), account.path(NAME).asString(""),
                hasOwnPermissions, isBlocked, account.path("usedDiskQuota").asLong(0) > 0);
    }

    private Map<String, Object> buildAccount(String domainId, String localPart, String displayName) {
        Map<String, Object> account = new HashMap<>();
        account.put(VARIANT, VARIANT_USER);
        account.put(NAME, localPart);
        account.put("domainId", domainId);
        account.put("description", displayName);
        account.put("credentials", Map.of());
        account.put("aliases", Map.of());
        account.put("memberGroupIds", Map.of());
        account.put("roles", Map.of(VARIANT, VARIANT_USER));
        account.put(PERMISSIONS, buildPermissions(false));
        account.put("quotas", Map.of());
        account.put("encryptionAtRest", Map.of(VARIANT, VARIANT_DISABLED));
        return account;
    }

    private Map<String, Object> buildAccessPatch(StalwartUserAccount account, boolean isBlocked) {
        if (!account.hasOwnPermissions()) {
            return Map.of(PERMISSIONS, buildPermissions(isBlocked));
        }
        // Whatever else an administrator set for this account stays as it is
        Map<String, Object> patch = new HashMap<>();
        for (String permission : OPENING_PERMISSIONS) {
            String given = ENABLED_PERMISSIONS;
            String taken = DISABLED_PERMISSIONS;
            if (isBlocked && BLOCKING_PERMISSIONS.contains(permission)) {
                given = DISABLED_PERMISSIONS;
                taken = ENABLED_PERMISSIONS;
            }
            patch.put(PERMISSIONS + "/" + given + "/" + permission, true);
            patch.put(PERMISSIONS + "/" + taken + "/" + permission, null);
        }
        return patch;
    }

    private Map<String, Object> buildPermissions(boolean isBlocked) {
        if (isBlocked) {
            // Denied outright, whatever its role gives
            return Map.of(VARIANT, VARIANT_MERGE, ENABLED_PERMISSIONS, Map.of(RECEIVE, true),
                    DISABLED_PERMISSIONS, allow(BLOCKING_PERMISSIONS));
        }
        return Map.of(VARIANT, VARIANT_MERGE, ENABLED_PERMISSIONS, allow(OPENING_PERMISSIONS),
                DISABLED_PERMISSIONS, Map.of());
    }

    private Map<String, Boolean> allow(List<String> permissions) {
        Map<String, Boolean> allowed = new HashMap<>();
        for (String permission : permissions) {
            allowed.put(permission, true);
        }
        return allowed;
    }

    private void ensureAccepted(boolean isAccepted, JsonNode refusal) {
        if (!isAccepted) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, refusal.path("type").asString(
                    refusal.path(VARIANT).asString("")));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
