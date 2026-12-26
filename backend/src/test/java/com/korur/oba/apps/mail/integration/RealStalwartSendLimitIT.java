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
 * A server where one person may write to two people an hour, so that the limit is reached with one mail.
 */
@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Mail against a real server with a small limit per sender")
class RealStalwartSendLimitIT {

    private RealStalwartServer server;
    private RealStalwartBench bench;

    @BeforeEach
    void startServer() throws IOException, InterruptedException, JOSEException {
        server = new RealStalwartServer(false, 2);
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

    private static MailboxWriteRequest written(String draftId, String... to) {
        return new MailboxWriteRequest(UUID.randomUUID(), MailboxKey.OWN, List.of(to), List.of(), "Offer", "Text",
                draftId, List.of());
    }

    private void nobodyGotIt() {
        // Longer than the server holds a sent mail back
        RealStalwartBench.pause(23000);
        assertThat(server.sink.delivered()).isEmpty();
        assertThat(bench.list(MailboxView.SENT, null)).isEmpty();
        bench.signIn(server.issuer.token(BERK), BERK, BERK);
        assertThat(bench.list(MailboxView.INBOX, null)).isEmpty();
    }

    @Nested
    @DisplayName("sendMail: more people than the limit")
    class SendMail {

        @Test
        @DisplayName("Nobody gets the mail, no address is named, and the draft stays")
        void overTheLimit_isNotSentToAnybody() {
            // Arrange: a draft to one person too many.
            String draftId = bench.writeService.saveDraft(
                    written(null, BERK, "dan@outside.example", "eve@outside.example")).draftId();

            // Act: send it.
            MailboxSentResponse sent = bench.writeService.sendMail(
                    written(draftId, BERK, "dan@outside.example", "eve@outside.example"));

            // Assert: the limit is the reason, and also the two who still counted get nothing.
            assertThat(sent).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.LIMIT_REACHED, List.of()));
            assertThat(bench.list(MailboxView.DRAFTS, null)).extracting(MailboxMessageSummaryResponse::id)
                    .containsExactly(draftId);
            nobodyGotIt();
        }

        @Test
        @DisplayName("At the limit every next mail says so, also to one good address")
        void nextMail_saysSoToo() {
            // Arrange: the hour is used up.
            assertThat(bench.writeService.sendMail(written(null, "dan@outside.example", "eve@outside.example"))
                    .outcome()).isEqualTo(MailSendOutcome.SENT);

            // Act: write to Berk.
            MailboxSentResponse sent = bench.writeService.sendMail(written(null, BERK));

            // Assert: Berk's address is not blamed.
            assertThat(sent).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.LIMIT_REACHED, List.of()));
        }

        @Test
        @DisplayName("A wrong address goes before the limit, and only that one is named")
        void wrongAddressToo_isNamedAlone() {
            // Act: one address without a mailbox, and one person too many.
            MailboxSentResponse sent = bench.writeService.sendMail(written(null, "ghost@test.example", BERK,
                    "dan@outside.example", "eve@outside.example"));

            // Assert: only the ghost is to be corrected.
            assertThat(sent).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.RECIPIENT_REFUSED,
                    List.of("ghost@test.example")));
            nobodyGotIt();
        }
    }
}
