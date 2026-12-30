package com.korur.oba.connect.inbox.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.dto.signal.InboxUnreadSignal;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.event.InboxChangedEvent;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.connect.realtime.dto.RealtimeFrameDecision;
import com.korur.oba.connect.realtime.dto.RealtimePrincipal;
import com.korur.oba.connect.realtime.helper.RealtimeDestinationAuthorizerRegistry;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Changes the inbox, by marking notifications as read and by notifying members, against the
 * Flyway-migrated PostgreSQL schema, with the access interceptor and the real app grants.
 *
 * Bigger picture:
 * Only the real stack shows that a member changes no notification but their own, that the returned count
 * already includes the change, and that each change is announced once and an unchanged inbox never.
 * Only a real commit shows that the new unread count is signalled after it, and not after a rollback.
 * The signals are sent on another thread, so a test waits for them, and other tests share the bus, so
 * a test looks only at the signals of its own members.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@RecordApplicationEvents
@DisplayName("Changing the inbox of a member")
class InboxCommandIT extends AbstractTenantIT {

    private static final String READ_PATH = "/inbox/notifications/{notificationId}/read";
    private static final String READ_ALL_PATH = "/inbox/notifications/read-all";
    private static final String UNREAD_COUNT = "$.data.unreadCount";
    private static final String ERROR_CODE = "$.error.code";
    private static final String NOTIFICATION_NOT_FOUND = "INB_NOT_001";
    private static final Instant READ_AT = Instant.parse("2026-03-04T05:06:07Z");
    // Clients use these names, so the tests spell them out.
    private static final String INBOX_QUEUE = "/queue/inbox";
    private static final String INBOX_SUBSCRIPTION = "/user/queue/inbox";
    // How long a signal may take to arrive, in milliseconds.
    private static final long SIGNAL_DEADLINE = 10_000;
    // How long no signal may arrive before a test accepts that none was sent, in milliseconds.
    private static final long QUIET_PERIOD = 1_500;

    @Autowired
    private ApplicationEvents applicationEvents;
    @Autowired
    private RealtimeSignalBus realtimeSignalBus;
    @Autowired
    private RealtimeDestinationAuthorizerRegistry realtimeDestinationAuthorizerRegistry;
    @Autowired
    private InboxService inboxService;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Nested
    @DisplayName("PUT /inbox/notifications/{notificationId}/read")
    class MarkRead {

        @Test
        @DisplayName("An unread notification becomes read, the answer counts what is left, and one change is announced")
        void unreadNotification_isRead() throws Exception {
            // Arrange: two unread notifications wait for the member.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID opened = anUnreadNotification(tenant.organization(), member, App.KAZAN);
            UUID waiting = anUnreadNotification(tenant.organization(), member, App.KALKAN);

            // Act: the member reads one of them.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_PATH, opened), jwtOf(member), null));

            // Assert
            // The answer counts the one that is left.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(1));
            // Only the opened notification has a read time.
            assertThat(findReadTime(opened)).isNotNull();
            assertThat(findReadTime(waiting)).isNull();
            // The change is announced once, for this member in this organization.
            assertThat(applicationEvents.stream(InboxChangedEvent.class).toList()).containsExactly(
                    new InboxChangedEvent(tenant.organization().getId(), List.of(member.getId())));
            // The member's open sessions are told that one is left.
            verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(
                    member.getId(), tenant.organization().getId(), INBOX_QUEUE, InboxUnreadSignal.of(1));
            // That is the only signal the member gets.
            verify(realtimeSignalBus).publishToUser(eq(member.getId()), any(), any(), any());
        }

        @Test
        @DisplayName("Reading a notification again succeeds, keeps the first read time and announces nothing")
        void readNotification_answersOkAndKeepsItsReadTime() throws Exception {
            // Arrange: the member has already read the notification.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID alreadyRead = aReadNotification(tenant.organization(), member, App.KAZAN);

            // Act: the member reads it again.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_PATH, alreadyRead), jwtOf(member), null));

            // Assert
            // The request succeeds and nothing is left to read.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(0));
            // The first read time stays.
            assertThat(findReadTime(alreadyRead)).isEqualTo(Timestamp.from(READ_AT));
            // The inbox did not change, so nothing is announced.
            assertThat(applicationEvents.stream(InboxChangedEvent.class).toList()).isEmpty();
            // The member's open sessions are told nothing.
            verify(realtimeSignalBus, after(QUIET_PERIOD).never()).publishToUser(
                    eq(member.getId()), any(), any(), any());
        }

        @Test
        @DisplayName("When the member cannot be told the new count, the request still succeeds and the reading stays")
        void failingSignal_keepsTheReading() throws Exception {
            // Arrange
            // An unread notification waits for the member.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID opened = anUnreadNotification(tenant.organization(), member, App.KAZAN);
            // No signal reaches this member.
            doThrow(new MessageDeliveryException("broker down")).when(realtimeSignalBus).publishToUser(
                    eq(member.getId()), eq(tenant.organization().getId()), any(), any());

            // Act: the member reads the notification.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_PATH, opened), jwtOf(member), null));

            // Assert
            // The request succeeds and nothing is left to read.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(0));
            // Telling the member was tried, so the failure did happen.
            verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(
                    member.getId(), tenant.organization().getId(), INBOX_QUEUE, InboxUnreadSignal.of(0));
            // The notification stays read.
            assertThat(findReadTime(opened)).isNotNull();
        }

        @Test
        @DisplayName("The notification of a colleague is not found and stays unread")
        void notificationOfAColleague_isNotFound() throws Exception {
            // Arrange: an unread notification waits for a colleague in the same organization.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            User colleague = tenant.admin().getUser();
            UUID ofTheColleague = anUnreadNotification(tenant.organization(), colleague, App.KAZAN);

            // Act: the member tries to read it.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_PATH, ofTheColleague), jwtOf(member), null));

            // Assert: the answer does not reveal that it exists, and it stays unread.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath(ERROR_CODE).value(NOTIFICATION_NOT_FOUND));
            assertThat(findReadTime(ofTheColleague)).isNull();
        }

        @Test
        @DisplayName("The member's own notification of another organization is not found and stays unread")
        void notificationOfAnotherOrganization_isNotFound() throws Exception {
            // Arrange
            // One person is a member of two organizations and can open Kazan in both.
            Tenant first = newTenant();
            Tenant second = newTenant();
            User member = first.member().getUser();
            createMember(second.organization(), member, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            // Their own notification waits in the second, so only the organization keeps it out of reach.
            UUID ofTheSecond = anUnreadNotification(second.organization(), member, App.KAZAN);

            // Act: the member tries to read it from the first organization.
            ResultActions answer = mockMvc.perform(in(first, put(READ_PATH, ofTheSecond), jwtOf(member), null));

            // Assert: it is not found there, and it stays unread.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath(ERROR_CODE).value(NOTIFICATION_NOT_FOUND));
            assertThat(findReadTime(ofTheSecond)).isNull();
        }

        @Test
        @DisplayName("A notification of an app the member cannot open is not found and stays unread")
        void notificationOfAClosedApp_isNotFound() throws Exception {
            // Arrange: the member can open only Kazan, and a notification of Kalkan waits for them.
            Tenant tenant = aTenantWhoseMemberOpensOnlyKazan();
            User member = tenant.member().getUser();
            UUID ofTheClosedApp = anUnreadNotification(tenant.organization(), member, App.KALKAN);

            // Act: the member tries to read it.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_PATH, ofTheClosedApp), jwtOf(member), null));

            // Assert: it is not found, and it stays unread.
            answer.andExpect(status().isNotFound()).andExpect(jsonPath(ERROR_CODE).value(NOTIFICATION_NOT_FOUND));
            assertThat(findReadTime(ofTheClosedApp)).isNull();
        }

        @Test
        @DisplayName("A notification id that is not a UUID is refused")
        void malformedId_isRefused() throws Exception {
            // Arrange: a signed-in member of an organization.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();

            // Act: the member sends an id that is no UUID.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_PATH, "not-a-uuid"), jwtOf(member), null));

            // Assert: the request is refused as malformed.
            answer.andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value("GEN_API_001"));
        }

        @Test
        @DisplayName("A request without the organization header is refused and the notification stays unread")
        void withoutOrganizationHeader_isRefused() throws Exception {
            // Arrange: an unread notification waits for the member.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID waiting = anUnreadNotification(tenant.organization(), member, App.KAZAN);

            // Act: the request names no organization.
            ResultActions answer = mockMvc.perform(put(READ_PATH, waiting).with(jwtOf(member)));

            // Assert: the answer says the header is missing, and the notification stays unread.
            answer.andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value("GEN_API_007"));
            assertThat(findReadTime(waiting)).isNull();
        }
    }

    @Nested
    @DisplayName("PUT /inbox/notifications/read-all")
    class MarkAllRead {

        @Test
        @DisplayName("Every unread notification becomes read, nothing is left to count, and one change is announced")
        void unreadNotifications_areAllRead() throws Exception {
            // Arrange: unread notifications of two apps wait for the member.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID ofKazan = anUnreadNotification(tenant.organization(), member, App.KAZAN);
            UUID ofSkills = anUnreadNotification(tenant.organization(), member, App.SKILLS);

            // Act: the member reads everything.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_ALL_PATH), jwtOf(member), null));

            // Assert
            // Nothing is left to read.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(0));
            // Both notifications have a read time.
            assertThat(findReadTime(ofKazan)).isNotNull();
            assertThat(findReadTime(ofSkills)).isNotNull();
            // The bulk change bypasses auditing, so it has to record the time of the change itself.
            assertThat(findUpdateTime(ofKazan)).isEqualTo(findReadTime(ofKazan));
            // Two notifications are one change of the inbox, so it is announced once, for this member.
            assertThat(applicationEvents.stream(InboxChangedEvent.class).toList()).containsExactly(
                    new InboxChangedEvent(tenant.organization().getId(), List.of(member.getId())));
            // The member's open sessions are told that nothing is left.
            verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(
                    member.getId(), tenant.organization().getId(), INBOX_QUEUE, InboxUnreadSignal.of(0));
            // That is the only signal the member gets.
            verify(realtimeSignalBus).publishToUser(eq(member.getId()), any(), any(), any());
        }

        @Test
        @DisplayName("With nothing unread the answer is 0, the first read time stays and nothing is announced")
        void nothingUnread_answersZero() throws Exception {
            // Arrange: the member has already read their only notification.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID alreadyRead = aReadNotification(tenant.organization(), member, App.KAZAN);

            // Act: the member reads everything.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_ALL_PATH), jwtOf(member), null));

            // Assert
            // The request succeeds and nothing is left to read.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(0));
            // The first read time stays.
            assertThat(findReadTime(alreadyRead)).isEqualTo(Timestamp.from(READ_AT));
            // The inbox did not change, so nothing is announced.
            assertThat(applicationEvents.stream(InboxChangedEvent.class).toList()).isEmpty();
            // The member's open sessions are told nothing.
            verify(realtimeSignalBus, after(QUIET_PERIOD).never()).publishToUser(
                    eq(member.getId()), any(), any(), any());
        }

        @Test
        @DisplayName("Notifications of an app the member cannot open stay unread")
        void closedAppNotifications_stayUnread() throws Exception {
            // Arrange: the member can open only Kazan, and notifications of Kazan and Kalkan wait for them.
            Tenant tenant = aTenantWhoseMemberOpensOnlyKazan();
            User member = tenant.member().getUser();
            UUID ofTheOpenApp = anUnreadNotification(tenant.organization(), member, App.KAZAN);
            UUID ofTheClosedApp = anUnreadNotification(tenant.organization(), member, App.KALKAN);

            // Act: the member reads everything.
            ResultActions answer = mockMvc.perform(in(tenant, put(READ_ALL_PATH), jwtOf(member), null));

            // Assert
            // The closed app is not counted, so nothing is left to read.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(0));
            // Only the notification the member could see has a read time.
            assertThat(findReadTime(ofTheOpenApp)).isNotNull();
            assertThat(findReadTime(ofTheClosedApp)).isNull();
        }

        @Test
        @DisplayName("Notifications of a colleague and of the member's other organization stay unread")
        void notificationsOfOthers_stayUnread() throws Exception {
            // Arrange
            // One person is a member of two organizations and has a colleague in the first.
            Tenant first = newTenant();
            Tenant second = newTenant();
            User member = first.member().getUser();
            User colleague = first.admin().getUser();
            createMember(second.organization(), member, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            // One notification waits for the member in each organization and one for the colleague.
            UUID ownInTheFirst = anUnreadNotification(first.organization(), member, App.KAZAN);
            UUID ownInTheSecond = anUnreadNotification(second.organization(), member, App.KAZAN);
            UUID ofTheColleague = anUnreadNotification(first.organization(), colleague, App.KAZAN);

            // Act: the member reads everything in the first organization.
            ResultActions answer = mockMvc.perform(in(first, put(READ_ALL_PATH), jwtOf(member), null));

            // Assert
            // Nothing is left to read in the first organization.
            answer.andExpect(status().isOk()).andExpect(jsonPath(UNREAD_COUNT).value(0));
            // Only the member's own notification of the first organization has a read time.
            assertThat(findReadTime(ownInTheFirst)).isNotNull();
            assertThat(findReadTime(ownInTheSecond)).isNull();
            assertThat(findReadTime(ofTheColleague)).isNull();
            // The member is told that nothing is left in the first organization.
            verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(
                    member.getId(), first.organization().getId(), INBOX_QUEUE, InboxUnreadSignal.of(0));
            // The member is told nothing in the second organization, whose inbox did not change.
            verify(realtimeSignalBus, after(QUIET_PERIOD).never()).publishToUser(
                    eq(member.getId()), eq(second.organization().getId()), any(), any());
            // The colleague is told nothing either; the wait above covers this check too.
            verify(realtimeSignalBus, never()).publishToUser(eq(colleague.getId()), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Notifying members")
    class Notify {

        @Test
        @DisplayName("Each recipient is told their own unread count, which includes the new notification")
        void severalRecipients_eachReceiveTheirOwnCount() {
            // Arrange: one unread notification already waits for the member and none for the admin.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            User admin = tenant.admin().getUser();
            anUnreadNotification(tenant.organization(), member, App.KAZAN);

            // Act: the owner's action notifies the member and the admin.
            inboxService.notify(aMentionByTheOwnerOf(tenant, member, admin));

            // Assert
            // The member now has two to read.
            verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(
                    member.getId(), tenant.organization().getId(), INBOX_QUEUE, InboxUnreadSignal.of(2));
            // The admin has only the new one.
            verify(realtimeSignalBus, timeout(SIGNAL_DEADLINE)).publishToUser(
                    admin.getId(), tenant.organization().getId(), INBOX_QUEUE, InboxUnreadSignal.of(1));
        }

        @Test
        @DisplayName("When the notification is rolled back, nobody is told anything")
        void rolledBackNotification_signalsNobody() {
            // Arrange: a member and an admin with an empty inbox.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            User admin = tenant.admin().getUser();
            InboxNotifyCommand mention = aMentionByTheOwnerOf(tenant, member, admin);

            // Act: both are notified in a transaction that is then undone.
            new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) -> {
                // The owner's action notifies the member and the admin.
                inboxService.notify(mention);
                // The action itself fails afterwards, so nothing of it may remain.
                transaction.setRollbackOnly();
            });

            // Assert
            // The change was announced, so only the rollback can keep the signals back.
            assertThat(applicationEvents.stream(InboxChangedEvent.class).toList()).containsExactly(
                    new InboxChangedEvent(tenant.organization().getId(), List.of(member.getId(), admin.getId())));
            // Nobody in the organization is told anything.
            verify(realtimeSignalBus, after(QUIET_PERIOD).never()).publishToUser(
                    any(), eq(tenant.organization().getId()), any(), any());
            // No notification is stored.
            assertThat(count("SELECT count(*) FROM shrine.inbox_notifications WHERE organization_id = ?",
                    tenant.organization().getId())).isZero();
        }
    }

    @Nested
    @DisplayName("Subscribing to the inbox queue")
    class Subscribe {

        @Test
        @DisplayName("A member may subscribe to their own inbox queue, and no other part of the application claims it")
        void inboxQueue_isOpenToTheMember() {
            // Arrange: the member has an open session in the organization.
            Tenant tenant = newTenant();
            RealtimePrincipal session = new RealtimePrincipal(tenant.member().getUser().getId(),
                    tenant.organization().getId(), Instant.now().plusSeconds(300));

            // Act: the session subscribes to the inbox queue.
            RealtimeFrameDecision decision =
                    realtimeDestinationAuthorizerRegistry.authorizeSubscribe(session, INBOX_SUBSCRIPTION);

            // Assert: the subscription goes through, which a second claim on the queue would prevent.
            assertThat(decision.passes()).isTrue();
        }
    }

    // A mention of the two recipients in Kazan, an app both can open, caused by the owner.
    private InboxNotifyCommand aMentionByTheOwnerOf(Tenant tenant, User firstRecipient, User secondRecipient) {
        return new InboxNotifyCommand(tenant.organization().getId(), tenant.owner().getUser().getId(),
                List.of(firstRecipient.getId(), secondRecipient.getId()), App.KAZAN,
                InboxNotificationKind.MENTIONED, "Access policy", "/pages/1");
    }

    // An organization that grants its member Kazan and nothing else, so every other app stays closed.
    private Tenant aTenantWhoseMemberOpensOnlyKazan() {
        Tenant tenant = newTenantWithoutGrants();
        jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                + "VALUES (?, ?::shrine_app_grant_app_enum, ?)", tenant.organization().getId(), App.KAZAN.name(),
                tenant.member().getUser().getId());
        return tenant;
    }

    // A notification of the app that the recipient has not read yet.
    private UUID anUnreadNotification(Organization organization, User recipient, App app) {
        return insertNotification(organization, recipient, app, null);
    }

    // A notification of the app that the recipient has read.
    private UUID aReadNotification(Organization organization, User recipient, App app) {
        return insertNotification(organization, recipient, app, Timestamp.from(READ_AT));
    }

    // The notification is there before the change under test, so its row goes straight into the table:
    // through the application it would be announced and signalled as a change of its own.
    private UUID insertNotification(Organization organization, User recipient, App app, Timestamp readAt) {
        UUID notificationId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.inbox_notifications
                    (id, organization_id, recipient_id, app, kind, subject, path, read_at)
                VALUES (?, ?, ?, CAST(? AS shrine_inbox_notification_app_enum),
                        CAST(? AS shrine_inbox_notification_kind_enum), ?, ?, ?)
                """, notificationId, organization.getId(), recipient.getId(), app.name(),
                InboxNotificationKind.MENTIONED.name(), "Access policy", "/pages/1", readAt);
        return notificationId;
    }

    // The stored time the notification was read; null while it is unread.
    private Timestamp findReadTime(UUID notificationId) {
        return jdbcTemplate.queryForObject("SELECT read_at FROM shrine.inbox_notifications WHERE id = ?",
                Timestamp.class, notificationId);
    }

    // The stored time the notification was last changed.
    private Timestamp findUpdateTime(UUID notificationId) {
        return jdbcTemplate.queryForObject("SELECT updated_at FROM shrine.inbox_notifications WHERE id = ?",
                Timestamp.class, notificationId);
    }
}
