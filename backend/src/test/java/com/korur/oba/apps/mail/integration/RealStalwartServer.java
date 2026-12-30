package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.springframework.util.FileSystemUtils;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import org.awaitility.Awaitility;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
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
    private static final Map<String, Object> OPEN = Map.of("@type", "Merge", "enabledPermissions",
            Map.of("authenticate", true, "emailReceive", true, "emailSend", true), "disabledPermissions", Map.of());

    // With the chart's settings a group has no rights of its own, and one without this one gets no mail
    private static final Map<String, Object> RECEIVING = Map.of("@type", "Merge", "enabledPermissions",
            Map.of("emailReceive", true), "disabledPermissions", Map.of());

    // The chart's files/stalwart-local-only.sieve
    private static final String LOCAL_ONLY = """
            if header :is "Auto-Submitted" "auto-generated" {
              stop;
            }
            let "i" "count(envelope.to)";
            while "i > 0" {
              let "i" "i - 1";
              let "domain" "email_part(envelope.to[i], 'domain')";
              if eval "!is_local_domain(domain)" {
                reject "550 5.7.1 Not sent: this server only delivers mail to its own domains, and ${domain} is not \
            one of them.";
                stop;
              }
            }
            """;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    final StalwartTestIssuer issuer;
    final StalwartSmtpSink sink;
    final Path directory;
    private final Path binary;
    private final int httpPort;
    private final int smtpPort;
    private final boolean isLocalOnly;
    private final int recipientsPerHour;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private String managementKey;
    private Process process;

    /** A server that hands mail for outside to a relay, or one that refuses it, as before outside mail is set up. */
    RealStalwartServer(boolean isLocalOnly) throws IOException, InterruptedException, JOSEException {
        this(isLocalOnly, 300);
    }

    /** The same with a limit of its own for the recipients one person may write to in an hour. */
    RealStalwartServer(boolean isLocalOnly, int recipientsPerHour)
            throws IOException, InterruptedException, JOSEException {
        this.isLocalOnly = isLocalOnly;
        this.recipientsPerHour = recipientsPerHour;
        binary = Path.of(System.getProperty("stalwart.binary")).toAbsolutePath();
        directory = Files.createTempDirectory("real-stalwart");
        Files.writeString(directory.resolve("config.json"), JSON.writeValueAsString(Map.of(
                "@type", "RocksDb", "path", directory.resolve("data").toString())));
        httpPort = findFreePort();
        smtpPort = findFreePort();
        issuer = new StalwartTestIssuer();
        sink = new StalwartSmtpSink();
        try {
            setUp();
            start();
        } catch (IOException | InterruptedException | RuntimeException exception) {
            // Nobody gets this server, so nobody else can stop what already runs
            closeAfter(exception);
            throw exception;
        }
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

    /** Puts a person into the shared mailbox info or takes them out, with the key of Oba. */
    void setInfoMember(String email, boolean isMember) throws IOException, InterruptedException {
        String personId = "";
        String infoId = "";
        for (JsonNode account : jmap(managementKey, "urn:stalwart:jmap", "x:Account/get", nullable("ids"))
                .path("list")) {
            if (email.startsWith(account.path("name").asString("") + "@")) {
                personId = account.path("id").asString("");
            }
            if ("info".equals(account.path("name").asString(""))) {
                infoId = account.path("id").asString("");
            }
        }
        Map<String, Object> membership = nullable("memberGroupIds/" + infoId);
        if (isMember) {
            membership.put("memberGroupIds/" + infoId, true);
        }
        ensureAccepted("x:Account", jmap(managementKey, "urn:stalwart:jmap", "x:Account/set",
                Map.of("update", Map.of(personId, membership))));
    }

    /** What the spam filter was taught about mails with a subject. Only the administrator sees that, so it restarts. */
    List<Boolean> taughtAsSpam(String subject) throws IOException, InterruptedException {
        stop();
        process = run(recovery());
        await("/healthz/live");
        List<Boolean> lessons = new ArrayList<>();
        JsonNode samples = admin("x:SpamTrainingSample/get", nullable("ids"));
        for (JsonNode sample : samples.path("list")) {
            if (subject.equals(sample.path("subject").asString(""))) {
                lessons.add(sample.path("isSpam").asBoolean());
            }
        }
        stop();
        start();
        return lessons;
    }

    /** Hands the server a mail from outside over SMTP, as another mail server does. */
    void deliver(String from, String to, String source) throws IOException {
        // The server takes five connections a second from one address, and every test comes from the same one
        RealStalwartBench.pause(250);
        try (Socket socket = new Socket("127.0.0.1", smtpPort);
             BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                     StandardCharsets.UTF_8))) {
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
        try {
            // The binary may not have started at all
            if (process != null) {
                stop();
            }
        } finally {
            issuer.close();
            sink.close();
        }
        FileSystemUtils.deleteRecursively(directory.resolve("data"));
    }

    private void closeAfter(Exception failure) {
        try {
            close();
        } catch (IOException | InterruptedException exception) {
            failure.addSuppressed(exception);
        }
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
        process = run(recovery());
        await("/healthz/live");
        writeSettings();
        writeAccounts();
        stop();
    }

    private Map<String, String> recovery() {
        return Map.of("STALWART_RECOVERY_MODE", "1", "STALWART_RECOVERY_MODE_BIND", "127.0.0.1",
                "STALWART_RECOVERY_MODE_PORT", String.valueOf(httpPort), "STALWART_RECOVERY_ADMIN", ADMIN);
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
        // A limit per person instead of the server's own, which counts everybody of a domain together
        replace("x:MtaInboundThrottle", Map.of(
                "address", Map.of("description", "Connections per address", "enable", true,
                        "key", Map.of("remoteIp", true), "rate", Map.of("count", 5, "period", 1000)),
                "domain", Map.of("description", "Mail of a domain to one recipient", "enable", true,
                        "key", Map.of("senderDomain", true, "rcpt", true),
                        "match", Map.of("match", Map.of(), "else", "is_empty(authenticated_as)"),
                        "rate", Map.of("count", 25, "period", 3_600_000)),
                "person", Map.of("description", "Recipients per signed-in sender", "enable", true,
                        "key", Map.of("authenticatedAs", true), "match", Map.of("match", Map.of(), "else",
                                "!is_empty(authenticated_as) && !is_empty(rcpt)"),
                        "rate", Map.of("count", recipientsPerHour, "period", 3_600_000))));
        set("x:SenderAuth", Map.of("dmarcVerify", Map.of("match", Map.of(), "else", "disable")));
        replace("x:Tracer", Map.of("console", Map.of("@type", "Stdout", "level", "info", "ansi", false)));
        if (isLocalOnly) {
            replace("x:SieveSystemScript", Map.of("local-only", Map.of("name", "local-only", "isActive", true,
                    "contents", LOCAL_ONLY)));
        }
        set("x:MtaStageData", Map.of("maxMessageSize", Map.of("match", Map.of(), "else", "36700160"),
                "script", buildScriptChoice(), "enableSpamFilter", Map.of("match", Map.of(), "else", "false")));
        String directoryId = create("x:Directory", Map.of("@type", "Oidc", "description", "Sign-in",
                "issuerUrl", issuer.url(), "claimUsername", "mail_address",
                "acceptedAudiences", Map.of(StalwartTestIssuer.AUDIENCE, true), "unscopedTokens", "reject"));
        // Whoever Stalwart creates at a sign-in lacks what opens a mailbox; Oba grants it to those it creates
        String personId = create("x:Role", Map.of("description", "oba-person", "enabledPermissions",
                buildPersonPermissions()));
        set("x:Authentication", Map.of("directoryId", directoryId,
                "defaultUserRoleIds", Map.of(personId, true)));
        set("x:Email", Map.of("maxMessageSize", 36_700_160, "maxAttachmentSize", 26_400_000));
        set("x:Jmap", Map.of("maxUploadSize", 36_700_160, "uploadQuota", 314_572_800,
                "maxConcurrentUploads", 1));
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

    private Map<String, Object> buildScriptChoice() {
        if (isLocalOnly) {
            return Map.of("match", Map.of("0", Map.of("if", "!is_empty(authenticated_as)", "then", "'local-only'")),
                    "else", "false");
        }
        return Map.of("match", Map.of(), "else", "false");
    }

    // The chart's list for the role of a person
    private Map<String, Boolean> buildPersonPermissions() {
        String all = "Get Changes Query QueryChanges Create Update Destroy";
        String some = "Get Changes Create Update Destroy";
        Map<String, String> verbs = Map.ofEntries(Map.entry("Mailbox", all),
                Map.entry("Email", all + " Copy Import Parse"), Map.entry("Thread", "Get Changes"),
                Map.entry("SearchSnippet", "Get"), Map.entry("Identity", some), Map.entry("EmailSubmission", all),
                Map.entry("VacationResponse", "Get Create Update Destroy"), Map.entry("Blob", "Get Copy Lookup Upload"),
                Map.entry("Quota", "Get Changes Query QueryChanges"),
                Map.entry("PushSubscription", "Get Create Update Destroy"), Map.entry("AddressBook", some),
                Map.entry("ContactCard", all + " Copy Parse"),
                Map.entry("Principal", "Get Changes Query QueryChanges GetAvailability"), Map.entry("Calendar", some),
                Map.entry("CalendarEvent", all + " Copy Parse"), Map.entry("CalendarEventNotification", "Get Query"),
                Map.entry("ParticipantIdentity", some));
        Map<String, Boolean> permissions = new HashMap<>();
        permissions.put("emailReceive", true);
        permissions.put("calendarAlarmsSend", true);
        permissions.put("calendarSchedulingSend", true);
        permissions.put("calendarSchedulingReceive", true);
        permissions.put("jmapCoreEcho", true);
        for (Map.Entry<String, String> entry : verbs.entrySet()) {
            for (String verb : entry.getValue().split(" ")) {
                permissions.put("jmap" + entry.getKey() + verb, true);
            }
        }
        return permissions;
    }

    private void writeAccounts() throws IOException, InterruptedException {
        String domainId = admin("x:Domain/query", Map.of()).path("ids").path(0).asString("");
        String infoId = create("x:Account", Map.of("@type", "Group", "name", "info", "domainId", domainId,
                "permissions", RECEIVING));
        create("x:Account", Map.of("@type", "Group", "name", "sales", "domainId", domainId,
                "permissions", RECEIVING));
        create("x:Account", Map.of("@type", "User", "name", "ayla", "domainId", domainId, "description",
                "Ayla Demir", "memberGroupIds", Map.of(infoId, true), "permissions", OPEN));
        create("x:Account", Map.of("@type", "User", "name", "berk", "domainId", domainId, "description",
                "Berk Yılmaz", "permissions", OPEN));
        // The narrowest account that can still change other accounts
        String managerId = create("x:Account", Map.of("@type", "User", "name", "oba-accounts", "domainId", domainId,
                "permissions", Map.of("@type", "Merge",
                        "enabledPermissions", Map.of("sysDomainGet", true, "sysDomainQuery", true,
                                "sysAccountGet", true, "sysAccountQuery", true, "sysAccountCreate", true,
                                "sysAccountUpdate", true, "liveDeliveryTest", true, "authenticate", true,
                                "emailReceive", true, "emailSend", true),
                        "disabledPermissions", Map.of("impersonate", true, "sysAccountDestroy", true))));
        JsonNode key = admin("x:ApiKey/set", Map.of("accountId", managerId, "create", Map.of("new",
                Map.of("description", "Oba", "permissions", Map.of("@type", "Disable",
                        "permissions", Map.of("liveDeliveryTest", true))))));
        managementKey = key.path("created").path("new").path("secret").asString("");
        if (managementKey.isEmpty()) {
            throw new IllegalStateException("No management key: " + key);
        }
    }

    private Map<String, Object> nullable(String name) {
        Map<String, Object> value = new HashMap<>();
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

    private void await(String path) {
        // A server that is still starting refuses the connection, and one that died never answers
        Awaitility.await("Stalwart starts, see " + directory.resolve("server.log")).atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(100)).ignoreExceptionsInstanceOf(IOException.class)
                .failFast("Stalwart stopped, see " + directory.resolve("server.log"), () -> !process.isAlive())
                .until(() -> http.send(HttpRequest.newBuilder(URI.create(url() + path)).build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode() == 200);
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
