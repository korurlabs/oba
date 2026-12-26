package com.korur.oba.support;

// 2. Third-party
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

// 3. Java SDK
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stands in for a Stalwart mail server in tests: a real HTTP server on a free loopback port. A token opens the
 * accounts a test gives it and nothing else, as on the real server; the answer to each method is set by the test.
 */
public final class StalwartServerStub implements AutoCloseable {

    /** One request the server got. */
    public record ReceivedRequest(String method, String path, String authorization, String contentType, byte[] body) {
    }

    /** What the server answers a file download with. */
    public record StoredBlob(String contentType, byte[] content) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    private final Map<String, String> sessionsByToken = new HashMap<>();
    private final Map<String, List<String>> accountsByToken = new HashMap<>();
    private final Map<String, List<String>> answersByMethod = new HashMap<>();
    private final Map<String, String> refusalsByMethod = new HashMap<>();
    private final Map<String, Runnable> actionsByMethod = new HashMap<>();
    private final Map<String, String> statesByType = new HashMap<>();
    private final Map<String, StoredBlob> blobs = new HashMap<>();
    private final List<ReceivedRequest> requests = new CopyOnWriteArrayList<>();
    private final List<JsonNode> calls = new CopyOnWriteArrayList<>();
    private int failureStatus;
    private int downloadFailureStatus;
    private String uploadAnswer = "{\"accountId\":\"a\",\"blobId\":\"blob-new\",\"type\":\"x/y\",\"size\":3}";
    private int failuresLeft = Integer.MAX_VALUE;
    private String failureBody;
    private boolean isBroken;

    public StalwartServerStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::answer);
        server.start();
    }

    /** The server's address, without a trailing slash. */
    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /**
     * Lets a token open its user's own account and the groups they are in.
     *
     * @param token  the access token
     * @param own    the id and the address of the user's own account
     * @param groups the ids of the group accounts, each with its address
     */
    public void allow(String token, Map.Entry<String, String> own, Map<String, String> groups) {
        Map<String, Object> accounts = new HashMap<>();
        accounts.put(own.getKey(), Map.of("name", own.getValue(), "isPersonal", true, "isReadOnly", false));
        List<String> ids = new ArrayList<>(List.of(own.getKey()));
        for (Map.Entry<String, String> group : groups.entrySet()) {
            accounts.put(group.getKey(), Map.of("name", group.getValue(), "isPersonal", false, "isReadOnly", false));
            ids.add(group.getKey());
        }
        sessionsByToken.put(token, JSON.writeValueAsString(Map.of(
                "accounts", accounts,
                "primaryAccounts", Map.of("urn:ietf:params:jmap:mail", own.getKey(),
                        "urn:ietf:params:jmap:calendars", own.getKey()),
                "apiUrl", "https://public.example.test/jmap/")));
        accountsByToken.put(token, ids);
    }

    /** Lets a token open a session with this content. */
    public void answerSession(String token, String session) {
        sessionsByToken.put(token, session);
    }

    /** Answers a method with these arguments, one after another; the last one stays. Without any it is left out. */
    public void answerMethod(String method, String... answers) {
        refusalsByMethod.remove(method);
        answersByMethod.put(method, new ArrayList<>(List.of(answers)));
    }

    /** Refuses a method with this JMAP error until it gets an answer. */
    public void refuseMethod(String method, String error) {
        refusalsByMethod.put(method, error);
    }

    /** Changes the state of a type, such as Email, as a change by somebody else does. */
    public void changeState(String type, String state) {
        statesByType.put(type, state);
    }

    /** Does something every time the method is called, before it is answered. */
    public void onCall(String method, Runnable action) {
        actionsByMethod.put(method, action);
    }

    /** Answers every upload with this from now on. */
    public void answerUpload(String answer) {
        uploadAnswer = answer;
    }

    /** Keeps a file a token of the account can download. */
    public void storeBlob(String accountId, String blobId, StoredBlob blob) {
        blobs.put(accountId + "/" + blobId, blob);
    }

    /** Answers every download with this status from now on, and the rest as usual. */
    public void failDownloadsWith(int status) {
        downloadFailureStatus = status;
    }

    /** Answers everything with this status from now on; one that redirects names another address of this server. */
    public void failWith(int status) {
        failWith(status, "{\"detail\":\"secret subject\"}");
    }

    /** Answers the next requests with this status and body, and the ones after them as always. */
    public void failWith(int status, String body, int times) {
        failuresLeft = times;
        failWith(status, body);
    }

    /** Answers everything with this status and body. */
    public void failWith(int status, String body) {
        failureStatus = status;
        failureBody = body;
    }

    /** Drops every connection from now on, after the request came in. */
    public void breakConnections() {
        isBroken = true;
    }

    /** Everything the server got, in order. */
    public List<ReceivedRequest> requests() {
        return requests;
    }

    /** The arguments of every call of a method, in order. */
    public List<JsonNode> callsOf(String method) {
        List<JsonNode> found = new ArrayList<>();
        for (JsonNode call : calls) {
            if (method.equals(call.path(0).asString(""))) {
                found.add(call.path(1));
            }
        }
        return found;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        String path = exchange.getRequestURI().getPath();
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        requests.add(new ReceivedRequest(exchange.getRequestMethod(), path, authorization,
                exchange.getRequestHeaders().getFirst("Content-Type"), body));
        String token = "";
        if (authorization != null && authorization.startsWith("Bearer ")) {
            token = authorization.substring("Bearer ".length());
        }
        if (isBroken) {
            exchange.close();
            return;
        }
        if (failureStatus != 0 && failuresLeft > 0) {
            failuresLeft--;
            exchange.getResponseHeaders().set("Location", url() + "/elsewhere");
            write(exchange, failureStatus, "application/json", failureBody);
            return;
        }
        if (!sessionsByToken.containsKey(token)) {
            write(exchange, 401, "application/json", "{\"status\":401}");
            return;
        }
        if (path.equals("/jmap/session")) {
            write(exchange, 200, "application/json", sessionsByToken.get(token));
            return;
        }
        if (path.startsWith("/jmap/download/")) {
            download(exchange, token, path);
            return;
        }
        if (path.startsWith("/jmap/upload/")) {
            write(exchange, 200, "application/json", uploadAnswer);
            return;
        }
        write(exchange, 200, "application/json", callMethods(token, JSON.readTree(body)));
    }

    private String callMethods(String token, JsonNode request) {
        List<Object> responses = new ArrayList<>();
        boolean isOutdated = false;
        for (JsonNode call : request.path("methodCalls")) {
            calls.add(call);
            String method = call.path(0).asString("");
            String callId = call.path(2).asString("");
            if (actionsByMethod.containsKey(method)) {
                actionsByMethod.get(method).run();
            }
            String accountId = call.path(1).path("accountId").asString("");
            List<String> answers = answersByMethod.get(method);
            String state = statesByType.getOrDefault(method.split("/")[0], "state-1");
            if (isOutdated) {
                responses.add(List.of("error", Map.of("type", "invalidResultReference"), callId));
                continue;
            }
            if (!state.equals(call.path(1).path("ifInState").asString(state))) {
                isOutdated = true;
                responses.add(List.of("error", Map.of("type", "stateMismatch"), callId));
                continue;
            }
            if (!accountId.isEmpty() && !accountsByToken.get(token).contains(accountId)) {
                responses.add(List.of("error", Map.of("type", "forbidden"), callId));
            } else if (refusalsByMethod.containsKey(method)) {
                responses.add(List.of("error", Map.of("type", refusalsByMethod.get(method)), callId));
            } else if (answers == null) {
                responses.add(List.of("error", Map.of("type", "unknownMethod"), callId));
            } else if (!answers.isEmpty()) {
                String next = answers.getFirst();
                if (answers.size() > 1) {
                    answers.removeFirst();
                }
                JsonNode answer = JSON.readTree(next);
                if (method.endsWith("/get") && !answer.has("state")) {
                    ((ObjectNode) answer).put("state", state);
                }
                responses.add(List.of(method, answer, callId));
            }
        }
        return JSON.writeValueAsString(Map.of("methodResponses", responses, "sessionState", "s"));
    }

    private void download(HttpExchange exchange, String token, String path) throws IOException {
        String[] parts = path.substring("/jmap/download/".length()).split("/");
        if (downloadFailureStatus != 0) {
            write(exchange, downloadFailureStatus, "application/json", "{}");
            return;
        }
        StoredBlob blob = blobs.get(parts[0] + "/" + parts[1]);
        if (blob == null || !accountsByToken.get(token).contains(parts[0])) {
            write(exchange, 404, "application/json", "{\"status\":404}");
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", blob.contentType());
        exchange.sendResponseHeaders(200, blob.content().length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(blob.content());
        } catch (IOException closedByClient) {
            // rule-10-no-op -- reason: a client that refuses a too large file hangs up, which the test asks for
        }
    }

    private void write(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
