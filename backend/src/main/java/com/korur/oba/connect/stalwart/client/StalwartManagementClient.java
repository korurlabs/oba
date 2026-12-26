package com.korur.oba.connect.stalwart.client;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartConflictException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.connect.stalwart.util.StalwartAccountUtil;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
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
        // Without the key nothing is asked
        ensureConfigured();
        // The filter may match more than the exact name
        JsonNode domains = send(buildSearch(METHOD_DOMAIN_QUERY, METHOD_DOMAIN_GET,
                Map.of(FIELD_NAME, domain))).path(FIELD_LIST);
        // The one with this name
        String domainId = selectIdByName(domains, domain);
        // Without it no account can be made or found
        ensureDomainFound(domainId, domain);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, DOMAIN_FOUND, domain);
        return domainId;
    }

    /**
     * Finds the accounts of a person by their address. A sign-in with a capital letter in the address makes an
     * account of its own, so there can be more than one.
     *
     * @param domainId  the server's id of the domain
     * @param localPart the part of the address before the @, in lower case
     * @return the accounts in every spelling, the one in lower case first
     * @throws BadGatewayException when one of them is not a person's
     */
    public List<StalwartUserAccount> findAccounts(String domainId, String localPart) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_FINDING, domainId);
        // Without the key nothing is asked
        ensureConfigured();
        // The account as Oba makes it
        JsonNode exact = send(buildSearch(METHOD_ACCOUNT_QUERY, METHOD_ACCOUNT_GET,
                Map.of(FIELD_NAME, localPart, FIELD_DOMAIN_ID, domainId))).path(FIELD_LIST);
        // Only the text filter takes no notice of capital letters; it finds other names too, and misses the shortest
        JsonNode similar = send(buildSearch(METHOD_ACCOUNT_QUERY, METHOD_ACCOUNT_GET,
                Map.of(FIELD_TEXT, localPart, FIELD_DOMAIN_ID, domainId))).path(FIELD_LIST);
        // Each once, the exact one first
        List<JsonNode> spellings = selectSpellings(exact, similar, localPart);
        // One that is not a person's stops everything
        List<StalwartUserAccount> accounts = readUsers(spellings);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_FOUND, domainId, accounts.size());
        return accounts;
    }

    /**
     * Reads a person's account by the server's id, which stays the same when the address changes.
     *
     * @param accountId the server's id
     * @return the account, or empty when it is gone
     * @throws BadGatewayException when it is not a person's
     */
    public Optional<StalwartUserAccount> readAccount(String accountId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_READING, accountId);
        // Without the key nothing is asked
        ensureConfigured();
        // One that is gone is not in the list
        JsonNode answer = send(buildCall(METHOD_ACCOUNT_GET, Map.of(FIELD_IDS, List.of(accountId))));
        // It was asked for by its id, so there is one or none
        Optional<StalwartUserAccount> account = selectFirst(readUsers(answer.path(FIELD_LIST)));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_READ, accountId, account.isPresent());
        return account;
    }

    /**
     * Creates a person's account, shut, so that one whose answer is lost lets nobody in. It gets no password: the
     * person signs in with Oba's own login only. When the person signs in just before, the server has made a shut one
     * at this address, which is then the answer.
     *
     * @param domainId    the server's id of the domain
     * @param localPart   the part of the address before the @
     * @param displayName the name others see
     * @return the account, which the caller opens
     * @throws BadGatewayException when the server refuses it, or when something else than a person has the address
     */
    public StalwartUserAccount createAccount(String domainId, String localPart, String displayName) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_CREATING, domainId);
        // Without the key nothing is asked
        ensureConfigured();
        // Create it, shut and without a password
        JsonNode answer = send(buildCall(METHOD_ACCOUNT_SET, Map.of(FIELD_CREATE, Map.of(CALL_ACCOUNT,
                StalwartAccountUtil.buildAccount(domainId, localPart, displayName)))));
        // The server names the account that has the address already
        Optional<StalwartUserAccount> occupant = readOccupant(answer, domainId, localPart);
        // The new one, or else that one
        StalwartUserAccount account = selectCreated(answer, occupant, localPart);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_CREATED, account.id());
        return account;
    }

    /**
     * Blocks a person's account or opens it again. A blocked account keeps its mail, and still gets new mail.
     *
     * @param account   the account
     * @param isBlocked whether to block it
     * @throws BadGatewayException when the server refuses it
     */
    public void changeAccess(StalwartUserAccount account, boolean isBlocked) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCESS_CHANGING, account.id(), isBlocked);
        // Without the key nothing is asked
        ensureConfigured();
        // Only the permissions that open it change
        JsonNode answer = send(buildCall(METHOD_ACCOUNT_SET, Map.of(FIELD_UPDATE, Map.of(account.id(),
                StalwartAccountUtil.buildAccessPatch(account, isBlocked)))));
        // The server names every account it changed
        ensureAccepted(answer.path(FIELD_UPDATED).has(account.id()),
                answer.path(FIELD_NOT_UPDATED).path(account.id()));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCESS_CHANGED, account.id(), isBlocked);
    }

    /**
     * Opens a person's account under their name.
     *
     * @param account     the account
     * @param displayName the name others see on their mail
     * @throws BadGatewayException when the server refuses it
     */
    public void openAccount(StalwartUserAccount account, String displayName) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_OPENING, account.id());
        // Without the key nothing is asked
        ensureConfigured();
        // The permissions that open it, and the name in the same change
        Map<String, Object> patch = new HashMap<>(StalwartAccountUtil.buildAccessPatch(account, false));
        patch.put(FIELD_DESCRIPTION, displayName);
        // Doing it twice changes nothing
        JsonNode answer = send(buildCall(METHOD_ACCOUNT_SET, Map.of(FIELD_UPDATE, Map.of(account.id(), patch))));
        // The server names every account it changed
        ensureAccepted(answer.path(FIELD_UPDATED).has(account.id()),
                answer.path(FIELD_NOT_UPDATED).path(account.id()));
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_OPENED, account.id());
    }

    private List<StalwartMethodCall> buildSearch(String queryMethod, String getMethod, Map<String, Object> filter) {
        StalwartMethodCall find = new StalwartMethodCall(queryMethod, Map.of(FIELD_FILTER, filter), CALL_FOUND);
        // Read what was found in the same request
        StalwartMethodCall read = new StalwartMethodCall(getMethod, Map.of(FIELD_IDS_FOUND_BY,
                Map.of(FIELD_RESULT_OF, CALL_FOUND, FIELD_NAME, queryMethod, FIELD_PATH, VALUE_PATH_IDS)),
                CALL_ANSWER);
        return List.of(find, read);
    }

    private List<StalwartMethodCall> buildCall(String method, Map<String, Object> arguments) {
        return List.of(new StalwartMethodCall(method, arguments, CALL_ANSWER));
    }

    private JsonNode send(List<StalwartMethodCall> calls) {
        for (int attempt = 1; ; attempt++) {
            try {
                // Always with Oba's own key, never with one of a user
                return jmapClient.callRepeatable(properties.getManagementApiKey(), USING_MANAGEMENT, calls)
                        .find(CALL_ANSWER);
            } catch (UnauthorizedException | ForbiddenException | NotFoundException exception) {
                // These speak to a user about their sign-in; here Oba's own key is wrong or may do too little
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, KEY_REFUSED, exception.getClass().getSimpleName());
                throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
            } catch (StalwartConflictException conflict) {
                // Given up, so it is an error now
                if (attempt == StalwartConstant.CONFLICT_ATTEMPTS) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CONFLICT_GIVEN_UP, conflict, attempt);
                    throw conflict;
                }
                // Everything asked for here ends the same when it is done twice
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, CONFLICT_AWAITED, attempt);
                try {
                    Thread.sleep(ThreadLocalRandom.current().nextInt(StalwartConstant.CONFLICT_WAIT_MIN_MILLIS,
                            StalwartConstant.CONFLICT_WAIT_MAX_MILLIS));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, CONFLICT_WAIT_INTERRUPTED);
                    throw conflict;
                }
            }
        }
    }

    private void ensureConfigured() {
        // A deployment can have mail without the key, and then nobody asks for this
        if (!properties.canManageAccounts()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NOT_CONFIGURED);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }

    private String selectIdByName(JsonNode objects, String name) {
        // Capitals make no difference in the name of a domain
        for (JsonNode object : objects) {
            if (name.equalsIgnoreCase(object.path(FIELD_NAME).asString(""))) {
                return object.path(FIELD_ID).asString("");
            }
        }
        return "";
    }

    private void ensureDomainFound(String domainId, String domain) {
        // An administrator of the mail server adds domains, Oba never does
        if (domainId.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, DOMAIN_MISSING, domain);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }

    private List<JsonNode> selectSpellings(JsonNode exact, JsonNode similar, String localPart) {
        List<JsonNode> spellings = new ArrayList<>();
        // The exact name
        for (JsonNode account : exact) {
            spellings.add(account);
        }
        // The same name with other capitals; the text filter finds the exact one again
        for (JsonNode account : similar) {
            String name = account.path(FIELD_NAME).asString("");
            if (name.equalsIgnoreCase(localPart) && !name.equals(localPart)) {
                spellings.add(account);
            }
        }
        return spellings;
    }

    private List<StalwartUserAccount> readUsers(Iterable<JsonNode> accounts) {
        List<StalwartUserAccount> users = new ArrayList<>();
        // In the same order
        for (JsonNode account : accounts) {
            String variant = account.path(FIELD_VARIANT).asString("");
            // A group or a resource with this address is not a person's to block or to open
            if (!VARIANT_USER.equals(variant)) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NOT_A_PERSON, variant);
                throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
            }
            JsonNode permissions = account.path(FIELD_PERMISSIONS);
            boolean hasOwnPermissions = !VARIANT_INHERIT.equals(permissions.path(FIELD_VARIANT)
                    .asString(VARIANT_INHERIT));
            users.add(new StalwartUserAccount(account.path(FIELD_ID).asString(""),
                    account.path(FIELD_NAME).asString(""), hasOwnPermissions,
                    StalwartAccountUtil.isBlocked(permissions)));
        }
        return users;
    }

    private Optional<StalwartUserAccount> readOccupant(JsonNode answer, String domainId, String localPart) {
        JsonNode refusal = answer.path(FIELD_NOT_CREATED).path(CALL_ACCOUNT);
        // Nobody has the address, or it was refused for another reason
        if (!ERROR_ADDRESS_TAKEN.equals(refusal.path(FIELD_TYPE).asString(""))) {
            return Optional.empty();
        }
        String occupantId = refusal.path(FIELD_OCCUPANT).path(FIELD_ID).asString("");
        // An alias takes an address too, so the account must have it as its own
        for (StalwartUserAccount account : findAccounts(domainId, localPart)) {
            if (account.id().equals(occupantId) && account.name().equals(localPart)) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ACCOUNT_THERE_ALREADY, occupantId);
                return Optional.of(account);
            }
        }
        return Optional.empty();
    }

    private StalwartUserAccount selectCreated(JsonNode answer, Optional<StalwartUserAccount> occupant,
                                              String localPart) {
        if (occupant.isPresent()) {
            return occupant.get();
        }
        String accountId = answer.path(FIELD_CREATED).path(CALL_ACCOUNT).path(FIELD_ID).asString("");
        // Without an id it was refused; the reason can quote the address, so only its kind is logged
        if (accountId.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED,
                    answer.path(FIELD_NOT_CREATED).path(CALL_ACCOUNT).path(FIELD_TYPE).asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return new StalwartUserAccount(accountId, localPart, true, true);
    }

    private Optional<StalwartUserAccount> selectFirst(List<StalwartUserAccount> accounts) {
        // The list leaves out one that is gone
        if (accounts.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(accounts.getFirst());
    }

    private void ensureAccepted(boolean isAccepted, JsonNode refusal) {
        // The reason can quote the address, so only its kind is logged
        if (!isAccepted) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CHANGE_REFUSED, refusal.path(FIELD_TYPE).asString(""));
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
