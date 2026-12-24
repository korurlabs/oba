package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxView;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.service.impl.MailAccountServiceImpl;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "stalwart.binary", matches = ".+")
@DisplayName("Mail accounts on a real Stalwart")
class RealStalwartAccountIT extends AbstractRealStalwartIT {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final UserQueryService userQueryService = mock(UserQueryService.class);
    private final OrganizationMemberQueryService memberQueryService = mock(OrganizationMemberQueryService.class);

    // The repositories stand in; the service and the management client are the real ones.
    private void sync(String name, OrganizationMemberStatus status) {
        MailAccountProperties properties = new MailAccountProperties();
        properties.setDomains(List.of(organizationId + ":" + RealStalwartServer.DOMAIN));
        User user = User.builder().id(userId).email(name + "@" + RealStalwartServer.DOMAIN).kind(UserKind.HUMAN)
                .status(UserStatus.ACTIVE)
                .profile(UserProfile.builder().firstName("Carol").lastName("Jansen").build()).build();
        when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId)))
                .thenReturn(List.of(user));
        when(memberQueryService.findMember(organizationId, userId)).thenReturn(Optional.of(
                OrganizationMember.builder().status(status)
                        .organization(Organization.builder().status(OrganizationStatus.ACTIVE).build()).build()));
        new MailAccountServiceImpl(properties, userQueryService, memberQueryService, bench.managementClient,
                bench.loggingService).syncAccount(organizationId, userId);
    }

    private Optional<StalwartUserAccount> account(String name) {
        return bench.managementClient.findAccount(
                bench.managementClient.findDomainId(RealStalwartServer.DOMAIN), name);
    }

    @Test
    @DisplayName("An account made in advance is the one the first sign-in opens, and doing it again changes nothing")
    void createdInAdvance() {
        // Act: twice, then sign in.
        sync("carol", OrganizationMemberStatus.ACTIVE);
        String created = account("carol").orElseThrow().id();
        sync("carol", OrganizationMemberStatus.ACTIVE);
        String opened = accountId("carol@TEST.Example");

        // Assert: one and the same account.
        assertThat(account("carol").orElseThrow().id()).isEqualTo(created);
        assertThat(opened).isEqualTo(created);
    }

    @Test
    @DisplayName("Blocking stops the still valid token and incoming mail; unblocking brings the mail back")
    void blockAndUnblock() throws IOException {
        // Arrange: somebody with mail and a token that stays valid.
        String dave = "dave@" + RealStalwartServer.DOMAIN;
        sync("dave", OrganizationMemberStatus.ACTIVE);
        String token = server.issuer.token(dave);
        RealStalwartBench.signIn(token);
        receive(MailboxView.INBOX, dave, "Before", "\nHi\n");

        // Act: the membership ends.
        sync("dave", OrganizationMemberStatus.DISABLED);
        sync("dave", OrganizationMemberStatus.DISABLED);

        // Assert: neither the old token nor a new one opens anything, and mail bounces.
        assertThat(account("dave").orElseThrow().isBlocked()).isTrue();
        assertThatThrownBy(() -> bench.jmapClient.findSession(token)).isInstanceOf(ApplicationException.class);
        assertThatThrownBy(() -> bench.queryService.listMail(MailboxView.INBOX, null))
                .isInstanceOf(ApplicationException.class);
        assertThatThrownBy(() -> bench.jmapClient.findSession(server.issuer.token(dave)))
                .isInstanceOf(ApplicationException.class);
        server.deliver("sam@outside.example", dave, source(dave, "While away", "\nHi\n"));
        RealStalwartBench.waitFor("the sender is told", () -> isBounced(dave));
        sync("dave", OrganizationMemberStatus.ACTIVE);
        assertThat(account("dave").orElseThrow().isBlocked()).isFalse();
        assertThat(find(MailboxView.INBOX, "Before")).hasSize(1);
        receive(MailboxView.INBOX, dave, "After", "\nHi\n");
        assertThat(find(MailboxView.INBOX, "While away")).isEmpty();
    }

    private static boolean isBounced(String address) {
        for (StalwartSmtpSink.Delivered mail : server.sink.delivered()) {
            if (mail.recipients().contains("sam@outside.example") && mail.source().contains(address)) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("The server takes capitals before the @ for another person, so the provider must send lower case")
    void capitalsOpenAnotherMailbox() {
        // Arrange: Berk, who has an account.
        String own = accountId(RealStalwartServer.BERK);

        // Act: the same address with a capital, and somebody the server never heard of.
        String capital = accountId("Berk@" + RealStalwartServer.DOMAIN);
        String stranger = accountId("zed@" + RealStalwartServer.DOMAIN);

        // Assert: both get a new, empty mailbox at their first sign-in.
        assertThat(capital).isNotEqualTo(own);
        assertThat(stranger).isNotIn(own, capital);
        assertThat(account("zed")).isPresent();
    }

    @Test
    @DisplayName("An account with permissions of its own keeps them through blocking and unblocking")
    void ownPermissions() throws IOException, InterruptedException {
        // Arrange: an administrator took one thing away from this person.
        sync("erin", OrganizationMemberStatus.ACTIVE);
        String id = account("erin").orElseThrow().id();
        server.jmap(server.managementKey(), "urn:stalwart:jmap", "x:Account/set", Map.of("update", Map.of(id,
                Map.of("permissions", Map.of("@type", "Merge", "enabledPermissions", Map.of(),
                        "disabledPermissions", Map.of("sieveAuthenticate", true))))));

        // Act: block and open.
        sync("erin", OrganizationMemberStatus.DISABLED);
        boolean isBlocked = account("erin").orElseThrow().isBlocked();
        sync("erin", OrganizationMemberStatus.ACTIVE);

        // Assert: what was set stays, what blocking added is gone.
        JsonNode permissions = server.jmap(server.managementKey(), "urn:stalwart:jmap", "x:Account/get",
                Map.of("ids", List.of(id), "properties", List.of("permissions")))
                .path("list").path(0).path("permissions");
        assertThat(isBlocked).isTrue();
        assertThat(permissions.path("disabledPermissions").propertyNames()).containsExactly("sieveAuthenticate");
        assertThat(accountId("erin@" + RealStalwartServer.DOMAIN)).isEqualTo(id);
    }

    @Test
    @DisplayName("The management key reads nobody's mail and destroys no account")
    void managementKeyIsNarrow() throws IOException, InterruptedException {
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
