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

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartSession;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.client.StalwartJmapClientLogConstant.*;

/**
 * Speaks JMAP with the Stalwart mail server: reads the session of a token and calls methods with it.
 *
 * The token is the signed-in user's own, given with every call and kept nowhere, so Stalwart decides what each
 * user may open and Oba cannot open more than that. No call here has a credential of Oba's own.
 * An answer may hold mail, and an exception of the HTTP client quotes the answer, so a failure is logged with its
 * status or class only. Calls are not retried, because a repeated send would be a second mail. The one exception is a
 * request the server turned away unread, because it has too many of the same person at once.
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
     * @throws NotFoundException when the token opens no mailbox
     */
    public StalwartSession findSession(String accessToken) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, SESSION_READING);
        // Ask the mail server what the token opens
        JsonNode answer = send(StalwartConstant.SESSION_PATH, accessToken, null);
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
     * @param accessToken  the signed-in user's own access token
     * @param capabilities the capabilities the methods belong to
     * @param calls        the methods
     * @return the answer to each call
     * @throws NotFoundException   when a call names a mailbox the user may not open, or a list is to go on after
     *                             something it no longer has
     * @throws StalwartOutcomeUnknownException when the server may have done some of it, but its answer is missing,
     *                                         unreadable or a failure
     * @throws BadGatewayException when the server was not reached or refused the request
     * @throws TooManyRequestsException when the server was still busy with the user's other requests after a wait
     */
    public StalwartMethodAnswers call(String accessToken, List<String> capabilities, List<StalwartMethodCall> calls) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, METHODS_CALLING, calls.size());
        // The request as JMAP writes it
        Map<String, Object> request = buildRequest(capabilities, calls);
        // Send it with the user's token
        JsonNode answer = send(StalwartConstant.API_PATH, accessToken, request);
        // A refused method ends the request, whatever the others answered
        ensureNoneRefused(answer);
        Map<String, JsonNode> answers = selectAnswers(answer);
        // Every call must have its answer, so no caller works with a gap
        ensureAnswered(calls, answers);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, METHODS_ANSWERED, answers.size());
        return new StalwartMethodAnswers(answers);
    }

    private JsonNode send(String path, String accessToken, Map<String, Object> request) {
        for (int attempt = 1; attempt < StalwartConstant.REQUEST_ATTEMPTS; attempt++) {
            try {
                return sendOnce(path, accessToken, request);
            } catch (TooManyRequestsException exception) {
                // Turned away unread, so sending it again cannot do anything twice
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, TURN_AWAITED, path, attempt);
                waitForTurn(path, exception);
            }
        }
        return sendOnce(path, accessToken, request);
    }

    private void waitForTurn(String path, TooManyRequestsException refusal) {
        try {
            Thread.sleep(StalwartConstant.REQUEST_WAIT);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, TURN_WAIT_INTERRUPTED, path);
            throw refusal;
        }
    }

    private JsonNode sendOnce(String path, String accessToken, Map<String, Object> request) {
        try {
            JsonNode answer;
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
            if (answer != null && answer.isObject()) {
                return answer;
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, path, "no JSON object");
            throw new StalwartOutcomeUnknownException();
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            if (status == HttpStatus.UNAUTHORIZED.value()) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, TOKEN_REFUSED, path);
                throw new UnauthorizedException(ExceptionSecurityError.UNAUTHORIZED);
            }
            if (status == HttpStatus.FORBIDDEN.value()) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, ACCESS_REFUSED, path);
                throw new ForbiddenException(ExceptionDomainStalwartError.SEC_ACCESS_REFUSED);
            }
            if (status == HttpStatus.BAD_REQUEST.value()
                    && exception.getResponseBodyAsString().contains(StalwartConstant.LIMIT_ERROR)) {
                throw new TooManyRequestsException(ExceptionDomainStalwartError.API_TOO_MANY_REQUESTS,
                        StalwartConstant.REQUEST_RETRY_AFTER);
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_REFUSED, path, status);
            if (exception.getStatusCode().is5xxServerError()) {
                throw new StalwartOutcomeUnknownException();
            }
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        } catch (RestClientException exception) {
            // The class only: the message of a parse failure quotes the answer, which may be mail
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, path, exception.getClass().getSimpleName());
            if (exception.getCause() instanceof ConnectException
                    || exception.getCause() instanceof HttpConnectTimeoutException) {
                // Nothing left Oba, so nothing can have happened there
                throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
            }
            throw new StalwartOutcomeUnknownException();
        }
    }

    private List<StalwartAccount> selectAccounts(JsonNode session) {
        List<StalwartAccount> accounts = new ArrayList<>();
        for (Map.Entry<String, JsonNode> account : session.path("accounts").properties()) {
            accounts.add(new StalwartAccount(account.getKey(), account.getValue().path("name").asString(""),
                    account.getValue().path("isPersonal").asBoolean(false)));
        }
        return accounts;
    }

    private StalwartAccount findOwnAccount(JsonNode session, List<StalwartAccount> accounts) {
        String ownAccountId = session.path("primaryAccounts").path(StalwartConstant.CAPABILITY_MAIL).asString("");
        for (StalwartAccount account : accounts) {
            if (account.id().equals(ownAccountId)) {
                return account;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, SESSION_WITHOUT_MAILBOX);
        throw new NotFoundException(ExceptionDomainStalwartError.NOT_MAILBOX_FOUND);
    }

    private Map<String, Object> buildRequest(List<String> capabilities, List<StalwartMethodCall> calls) {
        List<List<Object>> methodCalls = new ArrayList<>();
        for (StalwartMethodCall call : calls) {
            methodCalls.add(List.of(call.name(), call.arguments(), call.callId()));
        }
        return Map.of("using", capabilities, "methodCalls", methodCalls);
    }

    private void ensureNoneRefused(JsonNode answer) {
        boolean hasRefusedCreation = false;
        for (JsonNode methodResponse : answer.path("methodResponses")) {
            String callId = methodResponse.path(2).asString("");
            if (StalwartConstant.ANSWER_ERROR.equals(methodResponse.path(0).asString(""))) {
                String error = methodResponse.path(1).path("type").asString("");
                if (StalwartConstant.MAILBOX_OUT_OF_REACH_ERRORS.contains(error)) {
                    loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, METHOD_OUT_OF_REACH, callId, error);
                    throw new NotFoundException(ExceptionDomainStalwartError.NOT_MAILBOX_FOUND);
                }
                if (StalwartConstant.PAGE_START_MISSING_ERROR.equals(error)) {
                    loggingService.info(LOG_PREFIX, LogLayer.CLIENT, METHOD_OUT_OF_REACH, callId, error);
                    throw new NotFoundException(ExceptionDomainStalwartError.NOT_PAGE_START_FOUND);
                }
                if (StalwartConstant.REFERENCE_MISSING_ERROR.equals(error) && hasRefusedCreation) {
                    // Nothing happened here; the refused creation before it tells the caller why
                    continue;
                }
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, METHOD_FAILED, callId, error);
                throw new StalwartOutcomeUnknownException();
            }
            hasRefusedCreation = hasRefusedCreation || methodResponse.path(1).has(StalwartConstant.NOT_CREATED);
        }
    }

    private Map<String, JsonNode> selectAnswers(JsonNode answer) {
        Map<String, JsonNode> answers = new HashMap<>();
        for (JsonNode methodResponse : answer.path("methodResponses")) {
            String callId = methodResponse.path(2).asString("");
            // A method can add answers of its own under the same id; the first one is the method's
            if (!answers.containsKey(callId)) {
                answers.put(callId, methodResponse.path(1));
            }
        }
        return answers;
    }

    private void ensureAnswered(List<StalwartMethodCall> calls, Map<String, JsonNode> answers) {
        for (StalwartMethodCall call : calls) {
            if (!answers.containsKey(call.callId())) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_MISSING, call.callId());
                throw new StalwartOutcomeUnknownException();
            }
        }
    }
}
