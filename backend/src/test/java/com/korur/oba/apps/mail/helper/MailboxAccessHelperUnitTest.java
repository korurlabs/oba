package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

// 3. Java SDK
import java.io.IOException;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Opening the signed-in user's mailboxes")
class MailboxAccessHelperUnitTest {

    private MailTestBench bench;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Opening them")
    class Open {

        @Test
        @DisplayName("A user gets their own mailbox and the shared one of their own domain, not another domain's")
        void userInAGroup_opensOwnAndShared() {
            // Act: Ayla also shares sales@ of another domain.
            OpenMailboxes mailboxes = bench.accessHelper.open();

            // Assert: her own and info, opened with her own token.
            assertThat(mailboxes.accounts()).containsOnlyKeys(MailboxKey.OWN, MailboxKey.INFO);
            assertThat(mailboxes.ownAccountId()).isEqualTo(MailTestBench.AYLA_ACCOUNT);
            assertThat(bench.stalwart.requests().getFirst().authorization()).isEqualTo("Bearer " + MailTestBench.AYLA);
        }

        @Test
        @DisplayName("The token does not show when the mailboxes are written to a log")
        void asText_hidesTheToken() {
            // Act and Assert: only the names of the mailboxes.
            assertThat(bench.accessHelper.open().toString()).isEqualTo("OpenMailboxes[OWN, INFO]");
        }

        @Test
        @DisplayName("Without a mail server the user is told that mail is not available")
        void noServerSet_throwsServiceUnavailable() {
            // Arrange: no address is set, as in every installation that did not ask for mail.
            bench.properties.setInternalUrl("");

            // Act and Assert: 503, and nothing is called.
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(ServiceUnavailableException.class);
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("An API token opens no mailbox")
        void apiToken_throwsForbidden() {
            // Arrange: the request was authenticated by something other than the user's sign-in.
            SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("token", "secret"));

            // Act and Assert: refused before the mail server is asked.
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(ForbiddenException.class);
            assertThat(bench.stalwart.requests()).isEmpty();
        }

        @Test
        @DisplayName("Without any sign-in there is no mailbox")
        void noAuthentication_throwsForbidden() {
            // Arrange: nobody is signed in.
            SecurityContextHolder.clearContext();

            // Act and Assert: refused.
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("A token the mail server finds expired asks the user to sign in again")
        void expiredToken_throwsUnauthorized() {
            // Arrange: the token ended between Oba's check and the mail server's.
            bench.signIn("expired");

            // Act and Assert: 401.
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(UnauthorizedException.class);
        }

        @Test
        @DisplayName("A mail server that is down is reported as such")
        void serverDown_throwsBadGateway() {
            // Arrange: nothing listens.
            bench.stalwart.close();

            // Act and Assert: 502.
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(BadGatewayException.class);
        }
    }
}
