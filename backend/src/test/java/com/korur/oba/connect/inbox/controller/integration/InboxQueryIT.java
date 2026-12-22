package com.korur.oba.connect.inbox.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Runs the inbox endpoints against the Flyway-migrated PostgreSQL schema, with the access interceptor and
 * the real app grants.
 *
 * Bigger picture:
 * Only the real stack shows that the organization header, the signed-in user, the app grants and the native
 * app enum together keep a notification away from everyone it is not meant for.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@DisplayName("Reading the inbox of the signed-in member")
class InboxQueryIT extends AbstractTenantIT {

    private static final String UNREAD_COUNT_PATH = "/inbox/notifications/unread-count";
    private static final String UNREAD_COUNT = "$.data.unreadCount";
    private static final Instant READ_AT = Instant.parse("2026-03-04T05:06:07Z");

    @Nested
    @DisplayName("GET /inbox/notifications/unread-count")
    class CountUnread {

        @Test
        @DisplayName("A guest counts the apps open to guests, not Kaya or Otak, even when every app is granted")
        void guestWithEveryAppGranted_countsOnlyTheAppsOpenToGuests() throws Exception {
            // Arrange
            // A guest belongs to an organization that grants every app to everyone.
            Tenant tenant = newTenant();
            User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST)
                    .getUser();
            // One unread notification waits in each app.
            anUnreadNotification(tenant.organization(), guest, App.KAZAN);
            anUnreadNotification(tenant.organization(), guest, App.KALKAN);
            anUnreadNotification(tenant.organization(), guest, App.KAYA);
            anUnreadNotification(tenant.organization(), guest, App.OTAK);

            // Act and Assert: the guest counts the one of Kazan and the one of Kalkan.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(guest), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(2));
        }

        @Test
        @DisplayName("A member who can open no app counts nothing")
        void memberWithoutAnyApp_countsNothing() throws Exception {
            // Arrange
            // The organization grants no app, so its member can open none.
            Tenant tenant = newTenantWithoutGrants();
            User member = tenant.member().getUser();
            // Unread notifications of two apps wait for the member.
            anUnreadNotification(tenant.organization(), member, App.KAZAN);
            anUnreadNotification(tenant.organization(), member, App.KALKAN);

            // Act and Assert: the member gets 0, not a refusal.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(0));
        }

        @Test
        @DisplayName("A member who is granted only Kazan counts only the notifications of Kazan")
        void memberGrantedOneApp_countsOnlyThatApp() throws Exception {
            // Arrange
            // The organization grants the member Kazan and nothing else.
            Tenant tenant = newTenantWithoutGrants();
            User member = tenant.member().getUser();
            jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                    + "VALUES (?, ?::shrine_app_grant_app_enum, ?)", tenant.organization().getId(), App.KAZAN.name(),
                    member.getId());
            // One notification of Kazan and two of apps that stay closed wait for the member.
            anUnreadNotification(tenant.organization(), member, App.KAZAN);
            anUnreadNotification(tenant.organization(), member, App.KALKAN);
            anUnreadNotification(tenant.organization(), member, App.OTAK);

            // Act and Assert: only the one of Kazan is counted.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(1));
        }

        @Test
        @DisplayName("A member of two organizations counts only the notifications of the organization in the header")
        void memberOfTwoOrganizations_countsOnlyTheOrganizationOfTheHeader() throws Exception {
            // Arrange
            // One person is a member of two organizations.
            Tenant first = newTenant();
            Tenant second = newTenant();
            User member = first.member().getUser();
            createMember(second.organization(), member, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            // Two unread notifications wait in the first organization and one in the second.
            anUnreadNotification(first.organization(), member, App.KAZAN);
            anUnreadNotification(first.organization(), member, App.KALKAN);
            anUnreadNotification(second.organization(), member, App.KAZAN);

            // Act and Assert: the first organization answers with its two.
            mockMvc.perform(in(first, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(2));
            // The second organization answers with its one.
            mockMvc.perform(in(second, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(1));
        }

        @Test
        @DisplayName("The notifications of a colleague are never counted")
        void notificationsOfAColleague_areNotCounted() throws Exception {
            // Arrange
            // Two colleagues belong to one organization.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            User colleague = tenant.admin().getUser();
            // One unread notification waits for the member and two for the colleague.
            anUnreadNotification(tenant.organization(), member, App.KAZAN);
            anUnreadNotification(tenant.organization(), colleague, App.KAZAN);
            anUnreadNotification(tenant.organization(), colleague, App.KALKAN);

            // Act and Assert: the member counts only their own.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(1));
        }

        @Test
        @DisplayName("A request without the organization header is refused")
        void withoutOrganizationHeader_isRefused() throws Exception {
            // Arrange: a signed-in member of an organization.
            Tenant tenant = newTenant();

            // Act and Assert: the request names no organization, and the answer says the header is missing.
            mockMvc.perform(get(UNREAD_COUNT_PATH).with(jwtOf(tenant.member().getUser())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("GEN_API_007"));
        }

        @Test
        @DisplayName("Read notifications are left out of the count")
        void readAndUnreadNotifications_countsOnlyTheUnreadOnes() throws Exception {
            // Arrange
            // The member has two unread notifications and one they have read.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            anUnreadNotification(tenant.organization(), member, App.KAZAN);
            anUnreadNotification(tenant.organization(), member, App.KAYA);
            aReadNotification(tenant.organization(), member, App.KAZAN);

            // Act and Assert: the two unread ones are counted.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(2));
        }

        @Test
        @DisplayName("A member who has read everything counts nothing")
        void onlyReadNotifications_countsNothing() throws Exception {
            // Arrange
            // The member has read both of their notifications.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            aReadNotification(tenant.organization(), member, App.KAZAN);
            aReadNotification(tenant.organization(), member, App.KALKAN);

            // Act and Assert: nothing is left to count.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(0));
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"unread,false", "app,KAZAN", "page,0", "amount,51"})
        @DisplayName("Filters and paging in the request do not change the count")
        void filterOrPagingInTheRequest_leavesTheCountUnchanged(String parameter, String value) throws Exception {
            // Arrange
            // The member has an unread notification in each of two apps and one they have read.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            anUnreadNotification(tenant.organization(), member, App.KAZAN);
            anUnreadNotification(tenant.organization(), member, App.KALKAN);
            aReadNotification(tenant.organization(), member, App.KAZAN);

            // Act and Assert: the parameter is ignored, so the answer is still every unread notification.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH).param(parameter, value), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(UNREAD_COUNT).value(2));
        }
    }

    // A notification of the app that the recipient has not read yet.
    private void anUnreadNotification(Organization organization, User recipient, App app) {
        insertNotification(organization, recipient, app, null);
    }

    // A notification of the app that the recipient has read.
    private void aReadNotification(Organization organization, User recipient, App app) {
        insertNotification(organization, recipient, app, Timestamp.from(READ_AT));
    }

    // Nothing writes notifications through the application here, so the row goes straight into the table.
    private void insertNotification(Organization organization, User recipient, App app, Timestamp readAt) {
        jdbcTemplate.update("""
                INSERT INTO shrine.inbox_notifications
                    (id, organization_id, recipient_id, app, kind, subject, path, read_at)
                VALUES (?, ?, ?, CAST(? AS shrine_inbox_notification_app_enum),
                        CAST(? AS shrine_inbox_notification_kind_enum), ?, ?, ?)
                """, UUID.randomUUID(), organization.getId(), recipient.getId(), app.name(),
                InboxNotificationKind.MENTIONED.name(), "Access policy", "/pages/1", readAt);
    }
}
