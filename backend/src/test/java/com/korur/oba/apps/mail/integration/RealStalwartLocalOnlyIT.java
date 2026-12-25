package com.korur.oba.apps.mail.integration;

// 1. Framework-level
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
import com.korur.oba.apps.mail.dto.response.MailboxSentResponse;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.enums.MailboxView;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A server that sends nothing outside, as Oba starts with.
 */
@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Mail against a real server that sends nothing outside")
class RealStalwartLocalOnlyIT {

    private static MailboxWriteRequest written(String to, String subject) {
        return new MailboxWriteRequest(UUID.randomUUID(), MailboxKey.OWN, to, subject, "Text", null, List.of());
    }

    @Nested
    @DisplayName("sendMail: inside and outside")
    class SendMail {

        @Test
        @DisplayName("An address outside is named at once, and a mail to a colleague arrives")
        void addressOutside_isNamedAndNotSent() throws IOException, InterruptedException, JOSEException {
            try (RealStalwartServer server = new RealStalwartServer(true)) {
                // Arrange: Ayla is signed in.
                RealStalwartBench bench = new RealStalwartBench(server);
                String ayla = RealStalwartServer.AYLA;
                String berk = RealStalwartServer.BERK;
                bench.signIn(server.issuer.token(ayla), ayla, ayla);

                // Act: write to somebody outside, and to Berk.
                MailboxSentResponse outside = bench.writeService.sendMail(written("eve@outside.example", "Outside"));
                bench.writeService.sendMail(written(berk, "Inside"));

                // Assert: nothing of the first is left behind as sent, and the second arrives.
                assertThat(outside).isEqualTo(new MailboxSentResponse(null, MailSendOutcome.RECIPIENT_OUTSIDE,
                        List.of("eve@outside.example")));
                assertThat(bench.list(MailboxView.SENT, null)).hasSize(1);
                bench.signIn(server.issuer.token(berk), berk, berk);
                RealStalwartBench.waitFor("Inside arrives", () -> !bench.list(MailboxView.INBOX, null).isEmpty());
                assertThat(server.sink.delivered()).isEmpty();
            }
        }
    }
}
