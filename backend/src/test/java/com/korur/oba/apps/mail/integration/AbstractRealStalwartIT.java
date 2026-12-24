package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.enums.MailboxView;

/**
 * One mail server per test class, and the steps the tests share. Skipped unless -Dstalwart.binary names a Stalwart
 * binary: mvn test -Dtest='RealStalwart*IT' -Dstalwart.binary=/path/to/stalwart
 */
@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
abstract class AbstractRealStalwartIT {

    static final String CALENDARS = "urn:ietf:params:jmap:calendars";
    static final String MAIL = "urn:ietf:params:jmap:mail";

    static RealStalwartServer server;
    static RealStalwartBench bench;

    @BeforeAll
    static void startServer() throws IOException, InterruptedException, JOSEException {
        server = new RealStalwartServer();
        bench = new RealStalwartBench(server);
    }

    @AfterAll
    static void stopServer() throws IOException, InterruptedException {
        server.close();
    }

    @BeforeEach
    void signInAsAyla() {
        signIn(RealStalwartServer.AYLA);
    }

    static void signIn(String email) {
        RealStalwartBench.signIn(server.issuer.token(email));
    }

    /** A mail as another server writes it; the headers and the body follow the three that every mail has. */
    static String source(String to, String subject, String rest) {
        return "From: Sam Sender <sam@outside.example>\nTo: " + to + "\nSubject: " + subject + "\n" + rest;
    }

    /** Delivers a mail from outside and waits until it shows in the view of whoever is signed in. */
    static MailboxMessageSummaryResponse receive(MailboxView view, String to, String subject, String rest)
            throws IOException {
        server.deliver("sam@outside.example", to, source(to, subject, rest));
        return await(view, subject);
    }

    static MailboxMessageSummaryResponse await(MailboxView view, String subject) {
        RealStalwartBench.waitFor(subject + " in " + view, () -> !find(view, subject).isEmpty());
        return find(view, subject).getFirst();
    }

    static List<MailboxMessageSummaryResponse> find(MailboxView view, String subject) {
        List<MailboxMessageSummaryResponse> found = new ArrayList<>();
        for (MailboxMessageSummaryResponse mail : bench.queryService.listMail(view, null)) {
            if (subject.equals(mail.subject())) {
                found.add(mail);
            }
        }
        return found;
    }

    static String accountId(String email) {
        return bench.jmapClient.findSession(server.issuer.token(email)).ownAccount().id();
    }

    /** A mail of the signed-in person's own mailbox as the server keeps it, for what the app does not show. */
    static JsonNode stored(String email, String mailId, String... properties) throws IOException,
            InterruptedException {
        return server.jmap(server.issuer.token(email), MAIL, "Email/get", Map.of("accountId", accountId(email),
                "ids", List.of(mailId.substring(mailId.indexOf('.') + 1)), "properties", List.of(properties)))
                .path("list").path(0);
    }
}
