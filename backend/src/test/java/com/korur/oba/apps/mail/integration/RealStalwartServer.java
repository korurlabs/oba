package com.korur.oba.apps.mail.integration;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A Stalwart mail server of its own for one test class: a fresh data store, loopback ports, the settings the chart
 * writes, the test's sign-in provider, and a relay that keeps what would leave. The binary is named by the system
 * property stalwart.binary.
 *
 * The domain test.example has ayla, who is in the group info, berk, who is in no group, the group sales, and the
 * account whose key manages accounts.
 */
final class RealStalwartServer implements AutoCloseable {

    static final String DOMAIN = "test.example";
    static final String AYLA = "ayla@test.example";
    static final String BERK = "berk@test.example";

    private static final String ADMIN = "setup:only-for-this-test";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    final StalwartTestIssuer issuer;
    final StalwartSmtpSink sink;
    final Path directory;
    private final Path binary;
    private final int httpPort;
    private final int smtpPort;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private String managementKey;
    private Process process;

    RealStalwartServer() throws IOException, InterruptedException, JOSEException {
        binary = Path.of(System.getProperty("stalwart.binary")).toAbsolutePath();
        directory = Files.createTempDirectory("real-stalwart");
        issuer = new StalwartTestIssuer();
        sink = new StalwartSmtpSink();
        httpPort = findFreePort();
        smtpPort = findFreePort();
        Files.writeString(directory.resolve("config.json"), JSON.writeValueAsString(Map.of(
                "@type", "RocksDb", "path", directory.resolve("data").toString())));
        setUp();
        start();
    }

    String url() {
        return "http://127.0.0.1:" + httpPort;
    }

    String managementKey() {
        return managementKey;
    }

    void start() throws IOException, InterruptedException {
        process = run(Map.of());
        await("/healthz/live");
    }

    void stop() throws InterruptedException {
        process.destroy();
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
        }
    }

    /** Freezes the server: it still takes connections but answers nothing, as one that hangs does. */
    void freeze() throws IOException, InterruptedException {
        new ProcessBuilder("kill", "-STOP", String.valueOf(process.pid())).start().waitFor();
    }

    /** Ends the server at once, open connections and all. */
    void kill() throws InterruptedException {
        process.destroyForcibly().waitFor();
    }

    /** What the server answers a signed-in person, as raw JSON. For what the app itself cannot do. */
    JsonNode jmap(String token, String capability, String method, Map<String, Object> arguments)
            throws IOException, InterruptedException {
        return post("Bearer " + token, List.of("urn:ietf:params:jmap:core", capability), method, arguments);
    }

    /** Hands the server a mail from outside over SMTP, as another mail server does. */
    void deliver(String from, String to, String source) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", smtpPort)) {
            BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            OutputStream output = socket.getOutputStream();
            expect(input, "220");
            send(output, input, "EHLO sender.example", "250");
            send(output, input, "MAIL FROM:<" + from + ">", "250");
            send(output, input, "RCPT TO:<" + to + ">", "250");
            send(output, input, "DATA", "354");
            send(output, input, source.replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n.", "250");
            send(output, input, "QUIT", "221");
        }
    }

    @Override
    public void close() throws IOException, InterruptedException {
        stop();
        issuer.close();
        sink.close();
        new ProcessBuilder("rm", "-rf", directory.resolve("data").toString()).start().waitFor();
    }

    private Process run(Map<String, String> environment) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(binary.toString(), "--config",
                directory.resolve("config.json").toString());
        builder.environment().put("STALWART_HOSTNAME", "stalwart");
        builder.environment().putAll(environment);
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(directory.resolve("server.log").toFile()));
        return builder.start();
    }

    // Recovery mode is the vendor's way to write settings: no mail service runs and the administrator exists only here.
    private void setUp() throws IOException, InterruptedException {
        process = run(Map.of("STALWART_RECOVERY_MODE", "1", "STALWART_RECOVERY_MODE_BIND", "127.0.0.1",
                "STALWART_RECOVERY_MODE_PORT", String.valueOf(httpPort), "STALWART_RECOVERY_ADMIN", ADMIN));
        await("/healthz/live");
        writeSettings();
        writeAccounts();
        stop();
    }

    private void writeSettings() throws IOException, InterruptedException {
        String domainId = create("x:Domain", Map.of("name", DOMAIN,
                "certificateManagement", Map.of("@type", "Manual"), "dnsManagement", Map.of("@type", "Manual"),
                "dkimManagement", Map.of("@type", "Automatic")));
        set("x:SystemSettings", Map.of("defaultHostname", "mail." + DOMAIN, "defaultDomainId", domainId));
        replace("x:NetworkListener", Map.of(
                "smtp", Map.of("name", "smtp", "protocol", "smtp", "bind", Map.of("127.0.0.1:" + smtpPort, true)),
                "http", Map.of("name", "http", "protocol", "http", "bind", Map.of("127.0.0.1:" + httpPort, true),
                        "useTls", false)));
        set("x:Http", Map.of("allowedEndpoints", Map.of("match", Map.of(
                "0", Map.of("if", "count(split(to_lowercase(headers), 'authorization: basic')) > 1", "then", "403"),
                "1", Map.of("if", "!contains(['jmap', 'healthz'], split(path, '/')[1])", "then", "404")),
                "else", "200")));
        set("x:Security", nullable("authBanRate"));
        set("x:MtaStageRcpt", Map.of("allowRelaying",
                Map.of("match", Map.of(), "else", "!is_empty(authenticated_as)")));
        // The chart asks for no sign-in on port 25; the test listens elsewhere, so that is said outright
        set("x:MtaStageAuth", Map.of("saslMechanisms", Map.of("match", Map.of(), "else", "false"),
                "require", Map.of("match", Map.of(), "else", "false")));
        set("x:SenderAuth", Map.of("dmarcVerify", Map.of("match", Map.of(), "else", "disable")));
        replace("x:Tracer", Map.of("console", Map.of("@type", "Stdout", "level", "info", "ansi", false)));
        set("x:MtaStageData", Map.of("maxMessageSize", Map.of("match", Map.of(), "else", "36700160"),
                "enableSpamFilter", Map.of("match", Map.of(), "else", "false")));
        String directoryId = create("x:Directory", Map.of("@type", "Oidc", "description", "Sign-in",
                "issuerUrl", issuer.url(), "claimUsername", "email",
                "acceptedAudiences", Map.of(StalwartTestIssuer.AUDIENCE, true), "unscopedTokens", "reject"));
        set("x:Authentication", Map.of("directoryId", directoryId));
        replace("x:MtaRoute", Map.of("local", Map.of("@type", "Local", "name", "local"),
                "relay", Map.of("@type", "Relay", "name", "relay", "host", "127.0.0.1", "port", sink.port(),
                        "protocol", "smtp", "implicitTls", false, "auth", Map.of("@type", "None"))));
        replace("x:MtaTlsStrategy", Map.of("relay", Map.of("name", "relay", "startTls", "disable",
                "dane", "disable", "mtaSts", "disable")));
        set("x:MtaOutboundStrategy", Map.of(
                "route", Map.of("match", Map.of("0", Map.of("if", "is_local_domain(rcpt_domain)", "then", "'local'")),
                        "else", "'relay'"),
                "tls", Map.of("match", Map.of(), "else", "'relay'")));
    }

    private void writeAccounts() throws IOException, InterruptedException {
        String domainId = admin("x:Domain/query", Map.of()).path("ids").path(0).asString("");
        String infoId = create("x:Account", Map.of("@type", "Group", "name", "info", "domainId", domainId));
        create("x:Account", Map.of("@type", "Group", "name", "sales", "domainId", domainId));
        create("x:Account", Map.of("@type", "User", "name", "ayla", "domainId", domainId, "description",
                "Ayla Demir", "memberGroupIds", Map.of(infoId, true)));
        create("x:Account", Map.of("@type", "User", "name", "berk", "domainId", domainId, "description",
                "Berk Kaya"));
        // The narrowest account that can still change other accounts
        String managerId = create("x:Account", Map.of("@type", "User", "name", "oba-accounts", "domainId", domainId,
                "permissions", Map.of("@type", "Merge",
                        "enabledPermissions", Map.of("sysDomainGet", true, "sysDomainQuery", true,
                                "sysAccountGet", true, "sysAccountQuery", true, "sysAccountCreate", true,
                                "sysAccountUpdate", true),
                        "disabledPermissions", Map.of("impersonate", true, "sysAccountDestroy", true))));
        JsonNode key = admin("x:ApiKey/set", Map.of("accountId", managerId, "create", Map.of("new",
                Map.of("description", "Oba", "permissions", Map.of("@type", "Inherit")))));
        managementKey = key.path("created").path("new").path("secret").asString("");
        if (managementKey.isEmpty()) {
            throw new IllegalStateException("No management key: " + key);
        }
    }

    private Map<String, Object> nullable(String name) {
        Map<String, Object> value = new java.util.HashMap<>();
        value.put(name, null);
        return value;
    }

    private void set(String object, Map<String, Object> value) throws IOException, InterruptedException {
        ensureAccepted(object, admin(object + "/set", Map.of("update", Map.of("singleton", value))));
    }

    private String create(String object, Map<String, Object> value) throws IOException, InterruptedException {
        JsonNode answer = admin(object + "/set", Map.of("create", Map.of("new", value)));
        ensureAccepted(object, answer);
        return answer.path("created").path("new").path("id").asString("");
    }

    private void replace(String object, Map<String, Object> values) throws IOException, InterruptedException {
        for (JsonNode id : admin(object + "/query", Map.of()).path("ids")) {
            ensureAccepted(object, admin(object + "/set", Map.of("destroy", List.of(id.asString("")))));
        }
        ensureAccepted(object, admin(object + "/set", Map.of("create", values)));
    }

    private JsonNode admin(String method, Map<String, Object> arguments) throws IOException, InterruptedException {
        String basic = "Basic " + Base64.getEncoder().encodeToString(ADMIN.getBytes(StandardCharsets.UTF_8));
        return post(basic, List.of("urn:ietf:params:jmap:core", "urn:stalwart:jmap"), method, arguments);
    }

    private void ensureAccepted(String object, JsonNode answer) {
        if (answer.has("type") || answer.has("notCreated") || answer.has("notUpdated")
                || answer.has("notDestroyed")) {
            throw new IllegalStateException("Stalwart refused " + object + ": " + answer);
        }
    }

    private JsonNode post(String authorization, List<String> using, String method, Map<String, Object> arguments)
            throws IOException, InterruptedException {
        String body = JSON.writeValueAsString(Map.of("using", using,
                "methodCalls", List.of(List.of(method, arguments, "0"))));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url() + "/jmap/"))
                .header("Authorization", authorization)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException(method + " got " + response.statusCode() + " " + response.body());
        }
        return JSON.readTree(response.body()).path("methodResponses").path(0).path(1);
    }

    private void await(String path) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(60);
        while (Instant.now().isBefore(deadline) && process.isAlive()) {
            try {
                HttpResponse<Void> response = http.send(HttpRequest.newBuilder(URI.create(url() + path)).build(),
                        HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() == 200) {
                    return;
                }
            } catch (IOException notYet) {
                // rule-10-no-op -- reason: the server is still starting; the deadline below reports one that never does
                Thread.sleep(100);
                continue;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("Stalwart did not start, see " + directory.resolve("server.log"));
    }

    private int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    private void send(OutputStream output, BufferedReader input, String line, String code) throws IOException {
        output.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
        expect(input, code);
    }

    private void expect(BufferedReader input, String code) throws IOException {
        String line = input.readLine();
        while (line != null && line.length() > 3 && line.charAt(3) == '-') {
            line = input.readLine();
        }
        if (line == null || !line.startsWith(code)) {
            throw new IllegalStateException("SMTP answered " + line + " where " + code + " was expected");
        }
    }
}
