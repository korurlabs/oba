package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

// 2. Third-party
import com.nimbusds.jose.JOSEException;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.request.MailboxWriteRequest;
import com.korur.oba.apps.mail.dto.response.MailboxMessageSummaryResponse;
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;

import static com.korur.oba.apps.mail.integration.RealStalwartServer.AYLA;
import static com.korur.oba.apps.mail.integration.RealStalwartServer.BERK;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A server that sends nothing outside, as Oba starts with.
 */
@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Mail against a real server that sends nothing outside")
class RealStalwartLocalOnlyIT {

    private RealStalwartServer server;
    private RealStalwartBench bench;

    @BeforeEach
    void startServer() throws IOException, InterruptedException, JOSEException {
        server = new RealStalwartServer(true);
        bench = new RealStalwartBench(server);
        bench.signIn(server.issuer.token(AYLA), AYLA, AYLA);
    }

    @AfterEach
    void stopServer() throws IOException, InterruptedException {
        // A server that failed to start has stopped itself
        if (server != null) {
            server.close();
        }
    }

    private static MailboxWriteRequest written(String to, String subject) {
        return new MailboxWriteRequest(UUID.randomUUID(), MailboxKey.OWN, List.of(to), List.of(), subject, "Text", null,
                List.of());
    }

    @Nested
    @DisplayName("sendMail: inside and outside")
    class SendMail {

        @Test
        @DisplayName("An address outside is named at once, and nothing is sent")
        void addressOutside_isNamedAndNotSent() {
            // Act: write to somebody outside.
            MailboxSentResponse outside = bench.writeService.sendMail(written("eve@outside.example", "Outside"));

            // Assert: the address is named, no copy says it was sent, and nothing left.
            assertThat(outside).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.RECIPIENT_OUTSIDE,
                    List.of("eve@outside.example")));
            assertThat(bench.list(MailboxView.SENT, null)).isEmpty();
            assertThat(server.sink.delivered()).isEmpty();
        }

        @Test
        @DisplayName("A mail to a colleague arrives")
        void mailToAColleague_arrives() {
            // Act: write to Berk.
            bench.writeService.sendMail(written(BERK, "Inside"));

            // Assert: it is in Berk's inbox.
            bench.signIn(server.issuer.token(BERK), BERK, BERK);
            RealStalwartBench.waitFor("Inside arrives", () -> !bench.list(MailboxView.INBOX, null).isEmpty());
            assertThat(bench.list(MailboxView.INBOX, null)).extracting(MailboxMessageSummaryResponse::subject)
                    .containsExactly("Inside");
        }
    }
}
