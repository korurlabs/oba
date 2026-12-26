package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartSession;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartConflictException;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.connect.stalwart.util.StalwartLimitUtil;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
import static com.korur.oba.connect.stalwart.constant.client.StalwartJmapClientLogConstant.*;

/**
 * Speaks JMAP with the Stalwart mail server: reads the session of a token and calls methods with it.
 *
 * The token is the signed-in user's own, given with every call and kept nowhere, so Stalwart decides what each
 * user may open and Oba cannot open more than that. The one exception is {@link StalwartManagementClient}, which
 * sends Oba's management key to manage accounts, and never for mail.
 * An answer may hold mail, and an exception of the HTTP client quotes the answer, so a failure is logged with its
 * status or class only. A call is sent again only when the server turned it away unread, because too many of the user's
 * others were running: then it did nothing, so no mail goes out twice. After any other failure it may have done so.
 * The checks of an answer stay in the clients, because only they know the protocol.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartJmapClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartJmapClient.class);

    private final RestClient restClient;
    private final StalwartProperties properties;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient     a client with the mail server's timeouts that follows no redirect
     * @param properties     the mail server's settings
     * @param loggingService the logging service
     */
    public StalwartJmapClient(RestClient restClient, StalwartProperties properties, LoggingService loggingService) {
        this.restClient = restClient;
        this.properties = properties;
        this.loggingService = loggingService;
    }

    /**
     * Reads which mailboxes a token opens.
     *
     * @param accessToken the signed-in user's own access token
     * @return the user's own mailbox and those they share
     * @throws NotFoundException        when the token opens no mailbox
     * @throws TooManyRequestsException when the server was still busy with the user's other requests after a wait
     */
    public StalwartSession findSession(String accessToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SESSION_READING);
        // Ask the mail server what the token opens
        JsonNode answer = askInTurn(StalwartConstant.SESSION_PATH,
                () -> send(StalwartConstant.SESSION_PATH, accessToken, null));
        // Every account the user may open, their own and those of their groups
        List<StalwartAccount> accounts = selectAccounts(answer);
        // The mailbox the server names as the user's primary one is their own
        StalwartAccount ownAccount = findOwnAccount(answer, accounts);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SESSION_READ, accounts.size());
        return new StalwartSession(ownAccount, accounts);
    }

    /**
     * Calls methods in one request, in order.
     *
     * @param accessToken  the signed-in user's own access token, or Oba's key to manage accounts
     * @param capabilities the capabilities the methods belong to
     * @param calls        the methods
     * @return the answer to each call
     * @throws NotFoundException   when a call names a mailbox the user may not open, or a list is to go on after
     *                             something it no longer has
     * @throws ForbiddenException  when a call changes a mailbox the user may only read
     * @throws TooManyRequestsException when the server was still busy with the user's other requests after a wait
     * @throws BadGatewayException when the server was not reached or refused the request
     * @throws StalwartOutcomeUnknownException when the server may have done some of it, but its answer is missing,
     *                                         unreadable or a failure
     */
    public StalwartMethodAnswers call(String accessToken, List<String> capabilities, List<StalwartMethodCall> calls) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, METHODS_CALLING, calls.size());
        // The request as JMAP writes it
        Map<String, Object> request = buildRequest(capabilities, calls);
        // Send it with the user's token
        JsonNode answer = askInTurn(StalwartConstant.API_PATH,
                () -> send(StalwartConstant.API_PATH, accessToken, request));
        // A refused method ends the request, whatever the others answered
        Map<String, JsonNode> answers = selectAnswers(answer, false);
        // Every call must have its answer, so no caller works with a gap
        ensureAnswered(calls, answers);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, METHODS_ANSWERED, answers.size());
        return new StalwartMethodAnswers(answers);
    }

    /**
     * Calls methods in one request, for a caller that repeats them when the server asks for it. Everything the methods
     * do must end the same when it is done twice.
     *
     * @param accessToken  the signed-in user's own access token, or Oba's key to manage accounts
     * @param capabilities the capabilities the methods belong to
     * @param calls        the methods
     * @return the answer to each call
     * @throws StalwartConflictException when the server asks to try it again; the caller logs it when it gives up
     * @throws BadGatewayException       when the server was not reached or refused the request, and for the rest as
     *                                   {@link #call} does
     */
    public StalwartMethodAnswers callRepeatable(String accessToken, List<String> capabilities,
                                                List<StalwartMethodCall> calls) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, METHODS_CALLING, calls.size());
        // The request as JMAP writes it
        Map<String, Object> request = buildRequest(capabilities, calls);
        // Send it with the caller's token
        JsonNode answer = askInTurn(StalwartConstant.API_PATH,
                () -> send(StalwartConstant.API_PATH, accessToken, request));
        // A method the server wants to see again is told apart from a refused one
        Map<String, JsonNode> answers = selectAnswers(answer, true);
        // Every call must have its answer, so no caller works with a gap
        ensureAnswered(calls, answers);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, METHODS_ANSWERED, answers.size());
        return new StalwartMethodAnswers(answers);
    }

    private JsonNode askInTurn(String path, Supplier<JsonNode> request) {
        // An open page asks for more at once than the server works on for one person
        for (int attempt = 1; attempt < StalwartConstant.REQUEST_ATTEMPTS; attempt++) {
            try {
                return request.get();
            } catch (TooManyRequestsException refusal) {
                // Turned away unread, so sending it again cannot do anything twice
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, TURN_AWAITED, path, attempt);
                try {
                    Thread.sleep(StalwartConstant.REQUEST_WAIT);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, TURN_WAIT_INTERRUPTED, path);
                    throw refusal;
                }
            }
        }
        try {
            return request.get();
        } catch (TooManyRequestsException refusal) {
            // Given up, so it is an error now; the caller gets the refusal, with when to come back
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, TURN_GIVEN_UP, refusal, path,
                    StalwartConstant.REQUEST_ATTEMPTS);
            throw refusal;
        }
    }

    private JsonNode send(String path, String accessToken, Map<String, Object> request) {
        try {
            JsonNode answer;
            // The session is asked for with a GET, methods are called with a POST that names them
            if (request == null) {
                answer = restClient.get()
                        .uri(properties.buildAddress(path))
                        .headers(headers -> headers.setBearerAuth(accessToken))
                        .accept(MediaType.APPLICATION_JSON)
                        .retrieve()
                        .body(JsonNode.class);
            } else {
                answer = restClient.post()
                        .uri(properties.buildAddress(path))
                        .headers(headers -> headers.setBearerAuth(accessToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(request)
                        .retrieve()
                        .body(JsonNode.class);
            }
            // JMAP answers an object always; anything else comes from something that is no mail server
            if (answer != null && answer.isObject()) {
                return answer;
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NO_JSON_OBJECT, path);
            throw new StalwartOutcomeUnknownException();
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            // A token that is not accepted is a 401, so the web app lets the user sign in again
            if (status == HttpStatus.UNAUTHORIZED.value()) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, TOKEN_REFUSED, path);
                throw new UnauthorizedException(ExceptionSecurityError.UNAUTHORIZED);
            }
            // A user the server refuses, such as one with a blocked account, is told that they may not
            if (status == HttpStatus.FORBIDDEN.value()) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, ACCESS_REFUSED, path);
                throw new ForbiddenException(ExceptionDomainStalwartError.SEC_ACCESS_REFUSED);
            }
            // Too many requests of the same person at once
            if (status == HttpStatus.BAD_REQUEST.value()
                    && StalwartLimitUtil.isLimitReached(exception.getResponseBodyAsString(),
                    StalwartConstant.LIMIT_REQUESTS)) {
                throw new TooManyRequestsException(ExceptionDomainStalwartError.API_TOO_MANY_REQUESTS,
                        StalwartConstant.REQUEST_RETRY_AFTER);
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_REFUSED, path, status);
            // A server that fails may have done the work before it did
            if (exception.getStatusCode().is5xxServerError()) {
                throw new StalwartOutcomeUnknownException();
            }
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        } catch (RestClientException exception) {
            // The class only: the message of a parse failure quotes the answer, which may be mail
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, path, exception.getClass().getSimpleName());
            // Without a connection nothing left Oba, so nothing can have happened there
            if (exception.getCause() instanceof ConnectException
                    || exception.getCause() instanceof HttpConnectTimeoutException) {
                throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
            }
            throw new StalwartOutcomeUnknownException();
        }
    }

    private List<StalwartAccount> selectAccounts(JsonNode session) {
        List<StalwartAccount> accounts = new ArrayList<>();
        // Take every mailbox the token opens, with whether it is a person's or a group's
        for (Map.Entry<String, JsonNode> account : session.path(FIELD_ACCOUNTS).properties()) {
            accounts.add(new StalwartAccount(account.getKey(), account.getValue().path(FIELD_NAME).asString(""),
                    account.getValue().path(FIELD_IS_PERSONAL).asBoolean(false)));
        }
        return accounts;
    }

    private StalwartAccount findOwnAccount(JsonNode session, List<StalwartAccount> accounts) {
        String ownAccountId = session.path(FIELD_PRIMARY_ACCOUNTS).path(StalwartConstant.CAPABILITY_MAIL).asString("");
        // Look for the mailbox the server names as the user's own
        for (StalwartAccount account : accounts) {
            // It has to be among those the token opens; a name alone would open nothing
            if (account.id().equals(ownAccountId)) {
                return account;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, SESSION_WITHOUT_MAILBOX);
        throw new NotFoundException(ExceptionDomainStalwartError.NOT_MAILBOX_FOUND);
    }

    private Map<String, Object> buildRequest(List<String> capabilities, List<StalwartMethodCall> calls) {
        List<List<Object>> methodCalls = new ArrayList<>();
        // Write each method as JMAP wants it: its name, its arguments, and the id its answer comes back with
        for (StalwartMethodCall call : calls) {
            methodCalls.add(List.of(call.name(), call.arguments(), call.callId()));
        }
        return Map.of(FIELD_USING, capabilities, FIELD_METHOD_CALLS, methodCalls);
    }

    private Map<String, JsonNode> selectAnswers(JsonNode answer, boolean isRepeatable) {
        Map<String, JsonNode> answers = new HashMap<>();
        boolean isPartUndone = false;
        // Look at every answer; an error can stand at any place among them
        for (JsonNode methodResponse : answer.path(FIELD_METHOD_RESPONSES)) {
            String callId = methodResponse.path(2).asString("");
            boolean isError = StalwartConstant.ANSWER_ERROR.equals(methodResponse.path(0).asString(""));
            String error = methodResponse.path(1).path(FIELD_TYPE).asString("");
            // Only a caller that named a state gets this, and it knows that the method did nothing
            boolean isOutdated = isError && StalwartConstant.STATE_CHANGED_ERROR.equals(error);
            // Nothing was done here: the creation it builds on is not there, and that answer tells the caller why
            boolean isWithoutCreation = isPartUndone && StalwartConstant.REFERENCE_MISSING_ERROR.equals(error);
            // One refused method fails the request, so no caller goes on with half of an answer
            if (isError && !isOutdated && !isWithoutCreation) {
                // A mailbox the user may not open is not found, whether it exists or not
                if (StalwartConstant.MAILBOX_OUT_OF_REACH_ERRORS.contains(error)) {
                    loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, METHOD_OUT_OF_REACH, callId, error);
                    throw new NotFoundException(ExceptionDomainStalwartError.NOT_MAILBOX_FOUND);
                }
                // The mail the page goes on after was moved or deleted meanwhile, so the web app starts again
                if (StalwartConstant.PAGE_START_MISSING_ERROR.equals(error)) {
                    loggingService.info(LOG_PREFIX, LogLayer.CLIENT, PAGE_START_GONE, callId);
                    throw new NotFoundException(ExceptionDomainStalwartError.NOT_PAGE_START_FOUND);
                }
                // A mailbox the user may only read is known to them, so they are told that they may not change it
                if (StalwartConstant.ANSWER_READ_ONLY.equals(error)) {
                    loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, METHOD_READ_ONLY, callId);
                    throw new ForbiddenException(ExceptionDomainStalwartError.SEC_ACCESS_REFUSED);
                }
                // Refused for the moment only; for a caller that does not repeat it this is a failure like any other
                if (isRepeatable && StalwartConstant.CONFLICT_ERROR.equals(error)) {
                    loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, METHOD_CONFLICT, callId);
                    throw new StalwartConflictException();
                }
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, METHOD_FAILED, callId, error);
                // The methods before it were done, and this one perhaps too
                throw new StalwartOutcomeUnknownException();
            }
            // The caller looks again, so this is no failure
            if (isOutdated) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, METHOD_OUTDATED, callId);
            }
            isPartUndone = isPartUndone || isOutdated || methodResponse.path(1).hasNonNull(FIELD_NOT_CREATED);
            // A method can add answers of its own under the same id; the first one is the method's
            if (!answers.containsKey(callId)) {
                answers.put(callId, methodResponse.path(1));
            }
        }
        return answers;
    }

    private void ensureAnswered(List<StalwartMethodCall> calls, Map<String, JsonNode> answers) {
        // Go through what was asked, not through what was answered
        for (StalwartMethodCall call : calls) {
            // A gap is a failure of the mail server, because the caller cannot tell what happened
            if (!answers.containsKey(call.callId())) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_MISSING, call.callId());
                throw new StalwartOutcomeUnknownException();
            }
        }
    }
}
