package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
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

        @ParameterizedTest(name = "{0}")
        @NullSource
        @ValueSource(strings = {"berk@example.test", "Ayla@example.test", "ayla@other.test"})
        @DisplayName("A sign-in that does not exactly name the member's own mailbox never reaches the server")
        void otherMailboxInTheToken_throwsForbidden(String mailbox) {
            // Arrange: no mailbox, somebody else's, one with a capital letter, or one at another domain.
            bench.signIn(MailTestBench.AYLA, "ayla@example.test", MailTestBench.ORGANIZATION, mailbox);

            // Act and Assert: refused before the mail server is asked.
            assertRefused();
        }

        @Test
        @DisplayName("A mailbox that is shut on the mail server is told as no mailbox yet")
        void shutMailbox_throwsForbidden() {
            // Arrange: the right sign-in, but nobody opened the mailbox.
            bench.signIn(MailTestBench.AYLA);
            bench.stalwart.failWith(403);

            // Act and Assert: the same words as without one.
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(ForbiddenException.class)
                    .hasMessage(ExceptionDomainMailError.SEC_NO_MAILBOX.getMessage());
        }

        @Test
        @DisplayName("When the member's address changed, the mailbox of the old one is no longer theirs")
        void changedAddress_throwsForbidden() {
            // Arrange: the token still names the old mailbox.
            bench.signIn(MailTestBench.AYLA, "ayla.demir@example.test", MailTestBench.ORGANIZATION,
                    "ayla@example.test");

            // Act and Assert: refused before the mail server is asked.
            assertRefused();
        }

        @Test
        @DisplayName("A member whose address is not at the organization's domain has no mailbox")
        void addressElsewhere_throwsForbidden() {
            // Arrange: a private address in Oba, and a mailbox of the organization in the token.
            bench.signIn(MailTestBench.AYLA, "ayla@home.test", MailTestBench.ORGANIZATION, "ayla@example.test");

            // Act and Assert: refused before the mail server is asked.
            assertRefused();
        }

        @Test
        @DisplayName("The mailbox of one organization does not open from another")
        void otherOrganization_throwsForbidden() {
            // Arrange: the right mailbox, but the active organization has no mail domain.
            bench.signIn(MailTestBench.AYLA, "ayla@example.test", UUID.randomUUID(), "ayla@example.test");

            // Act and Assert: refused before the mail server is asked.
            assertRefused();
        }

        @Test
        @DisplayName("While no organization has a mail domain, nobody has a mailbox")
        void noDomainSet_throwsForbidden() {
            // Arrange: the setting is empty, as in every installation that does not set it.
            bench.accountProperties.setDomains(List.of());

            // Act and Assert: refused before the mail server is asked.
            assertRefused();
        }

        @Test
        @DisplayName("A request without a checked member opens nothing")
        void noMember_throwsForbidden() {
            // Arrange: the access check left no member with the request.
            bench.request.clearAttributes();

            // Act and Assert: refused before the mail server is asked.
            assertRefused();
        }

        @Test
        @DisplayName("An address with capital letters in Oba, and mailboxes at a domain of their own, open")
        void ownMailbox_opens() {
            // Arrange: the mail server is tried out at another domain.
            bench.accountProperties.setDomains(List.of(MailTestBench.ORGANIZATION + ":home.test:example.test"));
            bench.signIn(MailTestBench.AYLA, "Ayla@Home.test", MailTestBench.ORGANIZATION, "ayla@example.test");

            // Act and Assert: her own mailbox.
            assertThat(bench.accessHelper.open().ownAccountId()).isEqualTo(MailTestBench.AYLA_ACCOUNT);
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

        private void assertRefused() {
            assertThatThrownBy(() -> bench.accessHelper.open()).isInstanceOf(ForbiddenException.class)
                    .hasMessage(ExceptionDomainMailError.SEC_NO_MAILBOX.getMessage());
            assertThat(bench.stalwart.requests()).isEmpty();
        }
    }
}
