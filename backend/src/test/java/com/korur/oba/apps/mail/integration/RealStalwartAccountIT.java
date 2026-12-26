package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

// 4. Internal
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.helper.MailAccountRecorder;
import com.korur.oba.apps.mail.helper.MailAccountSyncHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.apps.mail.service.impl.MailAccountServiceImpl;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Mail accounts on a real Stalwart")
class RealStalwartAccountIT extends AbstractRealStalwartIT {

    private static final Map<String, Boolean> OPEN = Map.of("authenticate", true, "emailReceive", true,
            "emailSend", true);

    private static final String SIGN_IN_DOMAIN = "home.example";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final List<MailAccount> stored = new CopyOnWriteArrayList<>();
    private final MailAccountRepository repository = mock(MailAccountRepository.class);
    private final UserQueryService userQueryService = mock(UserQueryService.class);
    private final OrganizationMemberQueryService memberQueryService = mock(OrganizationMemberQueryService.class);
    private boolean isDatabaseDown;

    @BeforeEach
    void forgetFirstVisits() {
        reset(bench.accountService);
        bench.accountProperties.setDomains(List.of(RealStalwartBench.ORGANIZATION + ":" + RealStalwartServer.DOMAIN));
    }

    // The repositories stand in; the service and the management client are the real ones.
    private void sync(String name, OrganizationMemberStatus status) {
        service(name, status, RealStalwartServer.DOMAIN).syncAccount(organizationId, userId);
    }

    private MailAccountServiceImpl service(String name, OrganizationMemberStatus status, String emailDomain) {
        doAnswer(call -> {
            if (isDatabaseDown) {
                throw new IllegalStateException("no connection");
            }
            return storeIfAbsent(MailAccount.builder().userId(call.getArgument(0)).mailDomain(call.getArgument(1))
                    .accountId(call.getArgument(2)).build());
        }).when(repository).insertIfAbsent(any(), any(), any());
        when(repository.findAllByUserIdAndMailDomain(userId, RealStalwartServer.DOMAIN)).thenReturn(stored);
        doAnswer(call -> {
            for (MailAccount account : stored) {
                if (account.getAccountId().equals(call.getArgument(0))) {
                    return Optional.of(account);
                }
            }
            return Optional.empty();
        }).when(repository).findByAccountId(any());
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":" + emailDomain + ":" + RealStalwartServer.DOMAIN));
        User user = User.builder().id(userId).email(name + "@" + emailDomain).kind(UserKind.HUMAN)
                .status(UserStatus.ACTIVE)
                .profile(UserProfile.builder().firstName("Carol").lastName("Jansen").build()).build();
        when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId)))
                .thenReturn(List.of(user));
        when(memberQueryService.findMember(organizationId, userId)).thenReturn(Optional.of(
                OrganizationMember.builder().status(status).role(OrganizationMemberRole.MEMBER)
                        .organization(Organization.builder().status(OrganizationStatus.ACTIVE).build()).build()));
        MailAccountSyncHelper syncHelper = new MailAccountSyncHelper(properties, repository,
                new MailAccountRecorder(repository, bench.loggingService), new MailboxValidator(bench.loggingService),
                memberQueryService, bench.managementClient, bench.loggingService);
        return new MailAccountServiceImpl(properties, repository, syncHelper, userQueryService,
                bench.loggingService);
    }

    // As the unique account id in the database does it.
    private synchronized int storeIfAbsent(MailAccount added) {
        for (MailAccount account : stored) {
            if (account.getAccountId().equals(added.getAccountId())) {
                return 0;
            }
        }
        stored.add(added);
        return 1;
    }

    // The app makes the mailbox at the first visit, for a member who signs in at another domain.
    private void allowFirstVisit(String name, OrganizationMemberStatus status) {
        MailAccountServiceImpl service = service(name, status, SIGN_IN_DOMAIN);
        bench.accountProperties.setDomains(List.of(RealStalwartBench.ORGANIZATION + ":" + SIGN_IN_DOMAIN + ":"
                + RealStalwartServer.DOMAIN));
        doAnswer(call -> {
            service.openAccount(organizationId, userId);
            return null;
        }).when(bench.accountService).openAccount(any(), any());
        when(bench.accountService.hasAccount(any(), any()))
                .thenAnswer(call -> service.hasAccount(organizationId, userId));
    }

    private String readName(String accountId) throws IOException, InterruptedException {
        return manage("x:Account/get", Map.of("ids", List.of(accountId), "properties", List.of("description")))
                .path("list").path(0).path("description").asString("");
    }

    private List<StalwartUserAccount> accounts(String name) {
        return bench.managementClient.findAccounts(
                bench.managementClient.findDomainId(RealStalwartServer.DOMAIN), name);
    }

    private StalwartUserAccount account(String name) {
        return accounts(name).getFirst();
    }

    private static boolean isBounced(String address) {
        for (StalwartSmtpSink.Delivered mail : server.sink.delivered()) {
            if (mail.recipients().contains("sam@outside.example") && mail.source().contains(address)) {
                return true;
            }
        }
        return false;
    }

    private void assertRefused() {
        assertThatThrownBy(() -> bench.queryService.countMail()).isInstanceOf(ForbiddenException.class)
                .hasMessage("Your account has no mailbox yet. Ask an admin for help.");
    }

    private static JsonNode manage(String method, Map<String, Object> arguments) throws IOException,
            InterruptedException {
        return server.jmap(server.managementKey(), "urn:stalwart:jmap", method, arguments);
    }

    private static boolean hasMail(String token, String accountId) {
        try {
            return server.jmap(token, MAIL, "Email/query", Map.of("accountId", accountId)).path("ids").size() == 1;
        } catch (IOException | InterruptedException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Nested
    @DisplayName("syncAccount: the account of a member")
    class SyncAccount {

        @Test
        @DisplayName("An account made in advance is the one the first sign-in opens, also when it is made twice")
        void accountMadeInAdvance_isTheOneThatOpens() {
            // Act: twice, then sign in.
            sync("carol", OrganizationMemberStatus.ACTIVE);
            String created = account("carol").id();
            sync("carol", OrganizationMemberStatus.ACTIVE);
            String opened = accountId("carol@TEST.example");

            // Assert: one and the same account.
            assertThat(account("carol").id()).isEqualTo(created);
            assertThat(opened).isEqualTo(created);
        }

        // The mail server has the account, and Oba does not know of it.
        private String loseTheRecord(String name) {
            isDatabaseDown = true;
            assertThatThrownBy(() -> sync(name, OrganizationMemberStatus.ACTIVE))
                    .isInstanceOf(IllegalStateException.class);
            isDatabaseDown = false;
            return account(name).id();
        }

        @Test
        @DisplayName("A new account that Oba could not write down lets nobody in, until the retry opens it")
        void accountWithoutRecord_isShutUntilTheRetry() throws IOException {
            // Arrange: made at the mail server only.
            String lena = "lena@" + RealStalwartServer.DOMAIN;
            String created = loseTheRecord("lena");
            assertThat(account("lena").isBlocked()).isTrue();
            assertThatThrownBy(() -> bench.jmapClient.findSession(server.issuer.token(lena)))
                    .isInstanceOf(ApplicationException.class);

            // Act: the outbox tries again.
            sync("lena", OrganizationMemberStatus.ACTIVE);

            // Assert: the same account, open, and mail comes in.
            assertThat(accountId(lena)).isEqualTo(created);
            assertThat(stored).singleElement().satisfies(record ->
                    assertThat(record.getAccountId()).isEqualTo(created));
            bench.signIn(server.issuer.token(lena), lena, lena);
            receive(MailboxView.INBOX, lena, "At last", "\nHi\n");
        }

        @Test
        @DisplayName("When the address changes before the retry, the account Oba does not know stays shut")
        void accountWithoutRecordAtAnOldAddress_staysShut() {
            // Arrange: made at the mail server only.
            String mila = server.issuer.token("mila@" + RealStalwartServer.DOMAIN);
            String lost = loseTheRecord("mila");

            // Act: the outbox tries again for the new address.
            sync("mila.new", OrganizationMemberStatus.ACTIVE);

            // Assert: only the new one opens.
            assertThat(account("mila").id()).isEqualTo(lost);
            assertThat(account("mila").isBlocked()).isTrue();
            assertThat(account("mila.new").isBlocked()).isFalse();
            assertThatThrownBy(() -> bench.jmapClient.findSession(mila)).isInstanceOf(ApplicationException.class);
        }

        @Test
        @DisplayName("When the user is deleted before the retry, the account Oba does not know stays shut")
        void accountWithoutRecordOfADeletedUser_staysShut() {
            // Arrange: made at the mail server only.
            String nora = server.issuer.token("nora@" + RealStalwartServer.DOMAIN);
            String lost = loseTheRecord("nora");

            // Act: a deleted user has another address, and may have no mail.
            sync("deleted-user", OrganizationMemberStatus.DISABLED);

            // Assert: nobody signs in, and nothing was made or written down for the new address.
            assertThat(account("nora").id()).isEqualTo(lost);
            assertThat(account("nora").isBlocked()).isTrue();
            assertThat(stored).isEmpty();
            assertThatThrownBy(() -> bench.jmapClient.findSession(nora)).isInstanceOf(ApplicationException.class);
        }

        @Test
        @DisplayName("When the membership ends, neither the still valid token nor a new one opens the mailbox")
        void endedMembership_shutsTheMailbox() {
            // Arrange: somebody with a mailbox and a token that stays valid.
            String dave = "dave@" + RealStalwartServer.DOMAIN;
            sync("dave", OrganizationMemberStatus.ACTIVE);
            String token = server.issuer.token(dave);
            bench.signIn(token, dave, dave);
            assertThat(bench.list(MailboxView.INBOX, null)).isEmpty();

            // Act: the membership ends, and the outbox says so twice.
            sync("dave", OrganizationMemberStatus.DISABLED);
            sync("dave", OrganizationMemberStatus.DISABLED);

            // Assert: shut, at the server and in the app.
            assertThat(account("dave").isBlocked()).isTrue();
            assertThatThrownBy(() -> bench.jmapClient.findSession(token)).isInstanceOf(ApplicationException.class);
            assertThatThrownBy(() -> bench.list(MailboxView.INBOX, null)).isInstanceOf(ApplicationException.class);
            assertThatThrownBy(() -> bench.jmapClient.findSession(server.issuer.token(dave)))
                    .isInstanceOf(ApplicationException.class);
        }

        @Test
        @DisplayName("A mailbox that was shut and opened again has its old mail, what came meanwhile, and new mail")
        void reopenedMailbox_hasItsMail() throws IOException {
            // Arrange: somebody with a mail, whose membership ended, and a mail that came after that.
            String olga = "olga@" + RealStalwartServer.DOMAIN;
            sync("olga", OrganizationMemberStatus.ACTIVE);
            bench.signIn(server.issuer.token(olga), olga, olga);
            receive(MailboxView.INBOX, olga, "Before", "\nHi\n");
            sync("olga", OrganizationMemberStatus.DISABLED);
            server.deliver("sam@outside.example", olga, source(olga, "While away", "\nHi\n"));

            // Act: the membership goes on.
            sync("olga", OrganizationMemberStatus.ACTIVE);

            // Assert: all of it is there, and the sender got nothing back.
            assertThat(account("olga").isBlocked()).isFalse();
            assertThat(find(MailboxView.INBOX, "Before")).hasSize(1);
            receive(MailboxView.INBOX, olga, "After", "\nHi\n");
            assertThat(await(MailboxView.INBOX, "While away").subject()).isEqualTo("While away");
            assertThat(isBounced(olga)).isFalse();
        }

        @Test
        @DisplayName("An account that a sign-in made too early is shut, and Oba opens that one")
        void accountOfAnEarlySignIn_isOpened() throws IOException {
            // Arrange: somebody signs in before Oba made the account.
            String finn = "finn@" + RealStalwartServer.DOMAIN;
            String token = server.issuer.token(finn);
            assertThatThrownBy(() -> bench.jmapClient.findSession(token)).isInstanceOf(ApplicationException.class);
            List<StalwartUserAccount> early = accounts("finn");

            // Act: the membership is handled.
            sync("finn", OrganizationMemberStatus.ACTIVE);

            // Assert: the same account, now open, and mail arrives in it.
            assertThat(early).singleElement().satisfies(account -> assertThat(account.isBlocked()).isTrue());
            assertThat(accountId(finn)).isEqualTo(early.getFirst().id());
            bench.signIn(token, finn, finn);
            receive(MailboxView.INBOX, finn, "Welcome", "\nHi\n");
        }

        @Test
        @DisplayName("A shut account that Oba gave to nobody is opened with the mail that came to its address")
        void shutAccountWithMail_isOpenedWithIt() throws IOException {
            // Arrange: a sign-in made the account, and mail came before Oba knew of the person.
            String ines = "ines@" + RealStalwartServer.DOMAIN;
            bench.signIn(server.issuer.token(ines), ines, ines);
            assertRefused();
            server.deliver("sam@outside.example", ines, source(ines, "Before Oba", "\nHi\n"));

            // Act: the membership is handled.
            sync("ines", OrganizationMemberStatus.ACTIVE);

            // Assert: open, and the mail is there.
            assertThat(account("ines").isBlocked()).isFalse();
            assertThat(await(MailboxView.INBOX, "Before Oba").subject()).isEqualTo("Before Oba");
        }

        @Test
        @DisplayName("The account of a former colleague stays shut for whoever gets the address, who is told so")
        void accountOfAFormerColleague_staysShut() throws IOException {
            // Arrange: used by a colleague who left; the address is given to somebody else.
            String jan = "jan@" + RealStalwartServer.DOMAIN;
            sync("jan", OrganizationMemberStatus.ACTIVE);
            bench.signIn(server.issuer.token(jan), jan, jan);
            receive(MailboxView.INBOX, jan, "For the first Jan", "\nHi\n");
            sync("jan", OrganizationMemberStatus.DISABLED);
            MailAccount first = stored.removeLast();
            stored.add(MailAccount.builder().userId(UUID.randomUUID()).mailDomain(first.getMailDomain())
                    .accountId(first.getAccountId()).build());

            // Act and Assert: refused, still shut, and the user reads that there is no mailbox yet.
            assertThatThrownBy(() -> sync("jan", OrganizationMemberStatus.ACTIVE))
                    .isInstanceOf(InternalProcessException.class);
            assertThat(account("jan").isBlocked()).isTrue();
            bench.signIn(server.issuer.token(jan), jan, jan);
            assertRefused();
        }

        @Test
        @DisplayName("An account in capitals stays shut and does not keep the right one from being made")
        void accountInCapitals_staysShut() {
            // Arrange: a sign-in with a capital letter.
            String capital = server.issuer.token("Gwen@" + RealStalwartServer.DOMAIN);
            assertThatThrownBy(() -> bench.jmapClient.findSession(capital)).isInstanceOf(ApplicationException.class);

            // Act: the membership is handled.
            sync("gwen", OrganizationMemberStatus.ACTIVE);

            // Assert: the one in lower case opens, the other does not.
            assertThat(account("gwen").name()).isEqualTo("gwen");
            assertThat(accountId("gwen@" + RealStalwartServer.DOMAIN)).isEqualTo(account("gwen").id());
            assertThatThrownBy(() -> bench.jmapClient.findSession(capital)).isInstanceOf(ApplicationException.class);
        }

        @Test
        @DisplayName("Somebody in a shared mailbox is blocked and opened like everybody, and stays in it")
        void memberOfSharedMailbox_staysInIt() {
            // Act: get to know Ayla, then block and open her.
            sync("ayla", OrganizationMemberStatus.ACTIVE);
            sync("ayla", OrganizationMemberStatus.DISABLED);
            boolean isBlocked = account("ayla").isBlocked();
            sync("ayla", OrganizationMemberStatus.ACTIVE);

            // Assert: open again, with info.
            assertThat(isBlocked).isTrue();
            assertThat(bench.list(MailboxView.INFO, null)).isNotNull();
        }

        @Test
        @DisplayName("An account with permissions of its own keeps them through blocking and unblocking")
        void ownPermissions_areKept() throws IOException, InterruptedException {
            // Arrange: an administrator took one thing away from this person.
            sync("erin", OrganizationMemberStatus.ACTIVE);
            String id = account("erin").id();
            server.jmap(server.managementKey(), "urn:stalwart:jmap", "x:Account/set", Map.of("update", Map.of(id,
                    Map.of("permissions", Map.of("@type", "Merge", "enabledPermissions", OPEN,
                            "disabledPermissions", Map.of("sieveAuthenticate", true))))));

            // Act: block and open.
            sync("erin", OrganizationMemberStatus.DISABLED);
            boolean isBlocked = account("erin").isBlocked();
            sync("erin", OrganizationMemberStatus.ACTIVE);

            // Assert: what was set stays, what blocking added is gone.
            JsonNode permissions = server.jmap(server.managementKey(), "urn:stalwart:jmap", "x:Account/get",
                    Map.of("ids", List.of(id), "properties", List.of("permissions")))
                    .path("list").path(0).path("permissions");
            assertThat(isBlocked).isTrue();
            assertThat(permissions.path("disabledPermissions").propertyNames()).containsExactly("sieveAuthenticate");
            assertThat(accountId("erin@" + RealStalwartServer.DOMAIN)).isEqualTo(id);
        }
    }

    @Nested
    @DisplayName("createAccount: an account at the mail server")
    class CreateAccount {

        @Test
        @DisplayName("Making an account that a sign-in just made answers that one, shut")
        void accountMadeMeanwhile_isAnswered() {
            // Arrange: a sign-in that was faster.
            String hana = server.issuer.token("hana@" + RealStalwartServer.DOMAIN);
            assertThatThrownBy(() -> bench.jmapClient.findSession(hana)).isInstanceOf(ApplicationException.class);
            String domainId = bench.managementClient.findDomainId(RealStalwartServer.DOMAIN);

            // Act: make it.
            StalwartUserAccount account = bench.managementClient.createAccount(domainId, "hana", "Hana");

            // Assert: the one that is there.
            assertThat(account.id()).isEqualTo(account("hana").id());
            assertThat(account.isBlocked()).isTrue();
        }

        @Test
        @DisplayName("An account at the address of a shared mailbox is refused, and the shared mailbox is not answered")
        void addressOfASharedMailbox_isRefused() {
            // Arrange: the domain, in which info is a shared mailbox.
            String domainId = bench.managementClient.findDomainId(RealStalwartServer.DOMAIN);

            // Act and Assert: nobody gets info as their own account.
            assertThatThrownBy(() -> bench.managementClient.createAccount(domainId, "info", "Info"))
                    .isInstanceOf(ApplicationException.class);
        }
    }

    @Nested
    @DisplayName("open: the mailboxes of a sign-in")
    class Open {

        @Test
        @DisplayName("A sign-in of somebody without a mailbox is refused and leaves no account behind")
        void signInWithoutMailbox_leavesNoAccount() {
            // Arrange: no claim, the claim of somebody else, and the own one with a capital letter.
            String zed = "zed@" + RealStalwartServer.DOMAIN;
            String capital = "Zed@" + RealStalwartServer.DOMAIN;

            // Act and Assert: refused by Oba each time.
            bench.signIn(server.issuer.tokenWithoutMailbox(zed), zed, null);
            assertRefused();
            bench.signIn(server.issuer.token(RealStalwartServer.AYLA), zed, RealStalwartServer.AYLA);
            assertRefused();
            bench.signIn(server.issuer.token(capital), zed, capital);
            assertRefused();
            assertThat(accounts("zed")).isEmpty();
        }
    }

    @Nested
    @DisplayName("openAccount: the first visit to a mailbox at a domain of its own")
    class FirstVisit {

        // Everything the page asks for when it opens, at the same moment.
        private void visit(int requests) throws Exception {
            SecurityContext signIn = SecurityContextHolder.getContext();
            CyclicBarrier start = new CyclicBarrier(requests);
            try (ExecutorService threads = Executors.newFixedThreadPool(requests)) {
                List<Future<?>> answers = new ArrayList<>();
                for (int request = 0; request < requests; request++) {
                    answers.add(threads.submit(() -> {
                        SecurityContextHolder.setContext(signIn);
                        start.await();
                        return bench.queryService.countMail();
                    }));
                }
                for (Future<?> answer : answers) {
                    // Throws what the request answered
                    assertThat(answer.get()).isNotNull();
                }
            }
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"vera", "wout", "xeno", "yara", "zoe", "bram", "cato", "dirk", "evi", "fien"})
        @DisplayName("Requests that come at once all open the one account, under the member's name")
        void requestsAtOnce_openOneAccount(String name) throws Exception {
            // Arrange: a member for whom nothing was made in advance.
            String mailbox = name + "@" + RealStalwartServer.DOMAIN;
            allowFirstVisit(name, OrganizationMemberStatus.ACTIVE);
            service(name, OrganizationMemberStatus.ACTIVE, SIGN_IN_DOMAIN).syncAccount(organizationId, userId);
            assertThat(accounts(name)).isEmpty();
            bench.signIn(server.issuer.token(mailbox), name + "@" + SIGN_IN_DOMAIN, mailbox);

            // Act: the page opens.
            visit(6);

            // Assert: one account with one name and one record, which gets mail.
            assertThat(accounts(name)).singleElement()
                    .satisfies(account -> assertThat(account.isBlocked()).isFalse());
            assertThat(readName(account(name).id())).isEqualTo("Carol Jansen");
            assertThat(stored).singleElement().satisfies(record ->
                    assertThat(record.getAccountId()).isEqualTo(account(name).id()));
            receive(MailboxView.INBOX, mailbox, "Welcome", "\nHi\n");
        }

        @Test
        @DisplayName("Without a claim, or with another one, nothing is made")
        void otherClaim_makesNothing() {
            // Arrange: a member for whom Oba would make one.
            String uma = "uma@" + SIGN_IN_DOMAIN;
            allowFirstVisit("uma", OrganizationMemberStatus.ACTIVE);

            // Act and Assert: refused each time.
            bench.signIn(server.issuer.tokenWithoutMailbox(uma), uma, null);
            assertRefused();
            bench.signIn(server.issuer.token(RealStalwartServer.AYLA), uma, RealStalwartServer.AYLA);
            assertRefused();
            assertThat(accounts("uma")).isEmpty();
            assertThat(stored).isEmpty();
        }

        @Test
        @DisplayName("Somebody whose membership ended gets nothing opened")
        void endedMembership_opensNothing() {
            // Arrange: the token is still valid.
            String tess = "tess@" + RealStalwartServer.DOMAIN;
            allowFirstVisit("tess", OrganizationMemberStatus.DISABLED);
            bench.signIn(server.issuer.token(tess), "tess@" + SIGN_IN_DOMAIN, tess);

            // Act and Assert: refused, and what the sign-in made at the server is shut.
            assertRefused();
            assertThat(accounts("tess")).allSatisfy(account -> assertThat(account.isBlocked()).isTrue());
            assertThat(stored).isEmpty();
        }

        @Test
        @DisplayName("The account of a former colleague is not opened for whoever has the address now")
        void accountOfAColleague_staysShut() {
            // Arrange: it was opened for somebody else, who left.
            String rik = "rik@" + RealStalwartServer.DOMAIN;
            sync("rik", OrganizationMemberStatus.ACTIVE);
            sync("rik", OrganizationMemberStatus.DISABLED);
            MailAccount first = stored.removeLast();
            stored.add(MailAccount.builder().userId(UUID.randomUUID()).mailDomain(first.getMailDomain())
                    .accountId(first.getAccountId()).build());
            allowFirstVisit("rik", OrganizationMemberStatus.ACTIVE);
            bench.signIn(server.issuer.token(rik), "rik@" + SIGN_IN_DOMAIN, rik);

            // Act and Assert: refused, and still shut.
            assertRefused();
            assertThat(account("rik").isBlocked()).isTrue();
        }

        @Test
        @DisplayName("A mailbox that was made in advance earlier keeps its mail and stays open")
        void madeInAdvance_staysOpen() throws IOException {
            // Arrange: made while Oba still did so, with a mail in it.
            String siem = "siem@" + RealStalwartServer.DOMAIN;
            sync("siem", OrganizationMemberStatus.ACTIVE);
            bench.signIn(server.issuer.token(siem), siem, siem);
            receive(MailboxView.INBOX, siem, "Kept", "\nHi\n");

            // Act: the membership is handled with a sign-in domain of its own.
            service("siem", OrganizationMemberStatus.ACTIVE, SIGN_IN_DOMAIN).syncAccount(organizationId, userId);

            // Assert: open, with the mail.
            assertThat(account("siem").isBlocked()).isFalse();
            assertThat(find(MailboxView.INBOX, "Kept")).hasSize(1);
        }
    }

    @Nested
    @DisplayName("What the key of Oba may do")
    class ManagementKey {

        @Test
        @DisplayName("The key of Oba can make a shared mailbox and put a member into it")
        void sharedMailbox_canBeMade() throws IOException, InterruptedException {
            // Arrange: an organization's member, and the domain.
            String kim = "kim@" + RealStalwartServer.DOMAIN;
            sync("kim", OrganizationMemberStatus.ACTIVE);
            String domainId = bench.managementClient.findDomainId(RealStalwartServer.DOMAIN);
            String kimId = account("kim").id();

            // Act: the two calls of the go-live steps, and a change of access afterwards.
            JsonNode group = manage("x:Account/set", Map.of("create", Map.of("shared", Map.of("@type", "Group",
                    "name", "team", "domainId", domainId, "description", "Team", "permissions", Map.of("@type", "Merge",
                            "enabledPermissions", Map.of("emailReceive", true), "disabledPermissions", Map.of())))));
            String groupId = group.path("created").path("shared").path("id").asString("");
            JsonNode joined = manage("x:Account/set", Map.of("update", Map.of(kimId,
                    Map.of("memberGroupIds/" + groupId, true))));
            sync("kim", OrganizationMemberStatus.DISABLED);
            sync("kim", OrganizationMemberStatus.ACTIVE);
            String team = "team@" + RealStalwartServer.DOMAIN;
            server.deliver("sam@outside.example", team, source(team, "For the team", "\nHi\n"));

            // Assert: Kim opens it, and the mail is in it.
            assertThat(groupId).as(group.toString()).isNotEmpty();
            assertThat(joined.path("updated").has(kimId)).as(joined.toString()).isTrue();
            String token = server.issuer.token(kim);
            assertThat(bench.jmapClient.findSession(token).accounts()).extracting(StalwartAccount::id)
                    .contains(groupId);
            RealStalwartBench.waitFor("the mail in the shared mailbox", () -> hasMail(token, groupId));
            assertThat(isBounced(team)).isFalse();
        }

        @Test
        @DisplayName("The management key reads nobody's mail and destroys no account")
        void mailAndDestroying_areRefused() throws IOException, InterruptedException {
            // Arrange: Ayla has a mail.
            receive(MailboxView.INBOX, RealStalwartServer.AYLA, "Not for Oba", "\nHi\n");
            String aylaAccount = accountId(RealStalwartServer.AYLA);
            String key = server.managementKey();

            // Act: try with the key what a person can do with theirs.
            List<String> visible = new ArrayList<>();
            for (StalwartAccount account : bench.jmapClient.findSession(key).accounts()) {
                visible.add(account.name());
            }
            JsonNode mail = server.jmap(key, MAIL, "Email/query", Map.of("accountId", aylaAccount));
            JsonNode destroyed = server.jmap(key, "urn:stalwart:jmap", "x:Account/set",
                    Map.of("destroy", List.of(aylaAccount)));

            // Assert: only its own empty mailbox, and no destroying.
            assertThat(visible).containsExactly("oba-accounts@" + RealStalwartServer.DOMAIN);
            assertThat(mail.path("type").asString("")).isIn("accountNotFound", "forbidden");
            assertThat(destroyed.path("destroyed").size()).isZero();
            assertThatThrownBy(() -> bench.mailClient.listMailboxes(key, aylaAccount))
                    .isInstanceOf(ApplicationException.class);
        }
    }
}
