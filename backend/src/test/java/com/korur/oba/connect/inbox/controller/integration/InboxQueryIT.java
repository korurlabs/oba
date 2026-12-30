package com.korur.oba.connect.inbox.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.support.RequestStatements;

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
 * @updated 2026-12-22
 */
@DisplayName("Reading the inbox of the signed-in member")
class InboxQueryIT extends AbstractTenantIT {

    private static final String LIST_PATH = "/inbox/notifications";
    private static final String IDS = "$.data[*].id";
    private static final String APPS = "$.data[*].app";
    private static final String TOTAL = "$.pagination.totalElements";
    private static final String ERROR_CODE = "$.error.code";
    private static final String UNREAD_COUNT_PATH = "/inbox/notifications/unread-count";
    private static final String UNREAD_COUNT = "$.data.unreadCount";
    private static final Instant READ_AT = Instant.parse("2026-03-04T05:06:07Z");
    // The time of the latest notification in the tests that depend on the order.
    private static final Instant NEWEST = Instant.parse("2026-03-04T04:00:01Z");

    @Nested
    @DisplayName("GET /inbox/notifications")
    class ListNotifications {

        @Test
        @DisplayName("Notifications come newest first, whatever the order they were stored in")
        void notificationsStoredOutOfOrder_comeNewestFirst() throws Exception {
            // Arrange: the middle one is stored first, then the newest, then the oldest.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID middle = aNotificationOf(tenant, member, App.KAZAN, null, NEWEST.minusSeconds(60));
            UUID newest = aNotificationOf(tenant, member, App.KAZAN, null, NEWEST);
            UUID oldest = aNotificationOf(tenant, member, App.KAZAN, null, NEWEST.minusSeconds(120));

            // Act and Assert: they are sorted by the time they were written.
            mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, contains(newest.toString(), middle.toString(), oldest.toString())));
        }

        @Test
        @DisplayName("Notifications of one moment are paged in the order of their ids, none repeated or missing")
        void notificationsOfOneMoment_arePagedInIdOrder() throws Exception {
            // Arrange
            // The ids differ in their first digit; the database orders 8 and f after 1, Java would not.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID first = anIdStartingWith("1");
            UUID second = anIdStartingWith("8");
            UUID third = anIdStartingWith("f");
            // They are stored in another order, all with the same time.
            for (UUID id : List.of(second, third, first)) {
                insertNotification(tenant.organization(), member, App.KAZAN, null, id, null, NEWEST);
            }

            // Act and Assert: the first page holds the first two and the second page the last.
            mockMvc.perform(in(tenant, get(LIST_PATH + "?amount=2&page=1"), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, contains(first.toString(), second.toString())))
                    .andExpect(jsonPath(TOTAL).value(3));
            mockMvc.perform(in(tenant, get(LIST_PATH + "?amount=2&page=2"), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, contains(third.toString())))
                    .andExpect(jsonPath(TOTAL).value(3));
        }

        @ParameterizedTest(name = "\"{0}\" keeps {1}")
        @CsvSource({
                "'',                        kazanUnread kazanRead kalkanUnread kalkanRead",
                "'?amount=50',              kazanUnread kazanRead kalkanUnread kalkanRead",
                "'?unread=true',            kazanUnread kalkanUnread",
                "'?unread=false',           kazanRead kalkanRead",
                "'?app=KAZAN',              kazanUnread kazanRead",
                "'?unread=true&app=KAZAN',  kazanUnread"})
        @DisplayName("The filters on read state and app narrow the list, alone and together; the largest page does not")
        void filters_narrowTheList(String query, String kept) throws Exception {
            // Arrange
            // The member has a read and an unread notification in each of two apps, from new to old.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            Timestamp readAt = Timestamp.from(READ_AT);
            Map<String, UUID> notifications = Map.of(
                    "kazanUnread", aNotificationOf(tenant, member, App.KAZAN, null, NEWEST),
                    "kazanRead", aNotificationOf(tenant, member, App.KAZAN, readAt, NEWEST.minusSeconds(1)),
                    "kalkanUnread", aNotificationOf(tenant, member, App.KALKAN, null, NEWEST.minusSeconds(2)),
                    "kalkanRead", aNotificationOf(tenant, member, App.KALKAN, readAt, NEWEST.minusSeconds(3)));
            // These are the ones the filters keep.
            List<String> keptIds = new ArrayList<>();
            for (String name : kept.split(" ")) {
                keptIds.add(notifications.get(name).toString());
            }

            // Act and Assert: exactly those are listed and counted.
            mockMvc.perform(in(tenant, get(LIST_PATH + query), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, contains(keptIds.toArray())))
                    .andExpect(jsonPath(TOTAL).value(keptIds.size()));
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"page,0", "amount,0", "amount,51", "unread,maybe", "app,NOPE"})
        @DisplayName("A page or amount out of range and an unreadable filter are refused")
        void invalidPagingOrFilter_isRefused(String parameter, String value) throws Exception {
            // Arrange: a signed-in member of an organization.
            Tenant tenant = newTenant();

            // Act and Assert: the answer says that a value is invalid.
            mockMvc.perform(in(tenant, get(LIST_PATH).param(parameter, value), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath(ERROR_CODE).value("GEN_VAL_001"));
        }

        @Test
        @DisplayName("A member who is granted only Kazan sees only Kazan, as many as are counted as unread")
        void memberGrantedOneApp_seesOnlyThatApp() throws Exception {
            // Arrange
            // The organization grants the member Kazan and nothing else.
            Tenant tenant = newTenantWithoutGrants();
            User member = tenant.member().getUser();
            jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                    + "VALUES (?, ?::shrine_app_grant_app_enum, ?)", tenant.organization().getId(), App.KAZAN.name(),
                    member.getId());
            // Two unread notifications of Kazan and two of apps that stay closed wait for the member.
            for (App app : List.of(App.KAZAN, App.KAZAN, App.KALKAN, App.OTAK)) {
                anUnreadNotification(tenant.organization(), member, app);
            }

            // Act and Assert
            // The list holds the two of Kazan.
            mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(APPS, contains("KAZAN", "KAZAN")))
                    .andExpect(jsonPath(TOTAL).value(2));
            // The unread count is the same number.
            mockMvc.perform(in(tenant, get(UNREAD_COUNT_PATH), jwtOf(member), null))
                    .andExpect(jsonPath(UNREAD_COUNT).value(2));
            // Asking for a closed app gives an empty page, not a refusal.
            mockMvc.perform(in(tenant, get(LIST_PATH).param("app", "KALKAN"), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath(TOTAL).value(0));
        }

        @Test
        @DisplayName("A guest sees Kazan and Kalkan, not Skills, Otak or Drive, even when every app is granted")
        void guestWithEveryAppGranted_seesOnlyTheAppsOpenToGuests() throws Exception {
            // Arrange: one notification waits in each app for a guest of an organization that grants every app.
            Tenant tenant = newTenant();
            User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST)
                    .getUser();
            for (App app : List.of(App.KAZAN, App.KALKAN, App.SKILLS, App.OTAK, App.DRIVE)) {
                anUnreadNotification(tenant.organization(), guest, app);
            }

            // Act and Assert: only the two apps open to guests are listed and counted.
            mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(guest), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(APPS, containsInAnyOrder("KAZAN", "KALKAN")))
                    .andExpect(jsonPath(TOTAL).value(2));
        }

        @Test
        @DisplayName("A member who can open no app gets an empty page")
        void memberWithoutAnyApp_getsAnEmptyPage() throws Exception {
            // Arrange: a notification waits for a member of an organization that grants no app.
            Tenant tenant = newTenantWithoutGrants();
            User member = tenant.member().getUser();
            anUnreadNotification(tenant.organization(), member, App.KAZAN);

            // Act and Assert: the page is empty, not refused.
            mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0))
                    .andExpect(jsonPath(TOTAL).value(0));
        }

        @Test
        @DisplayName("A member sees neither their notifications of another organization nor those of a colleague")
        void otherOrganizationAndColleague_areLeftOut() throws Exception {
            // Arrange
            // One person is a member of two organizations and has one notification in each.
            Tenant first = newTenant();
            Tenant second = newTenant();
            User member = first.member().getUser();
            createMember(second.organization(), member, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            UUID ofFirst = aNotificationOf(first, member, App.KAZAN, null, NEWEST);
            UUID ofSecond = aNotificationOf(second, member, App.KAZAN, null, NEWEST);
            // A colleague in the first organization has two.
            anUnreadNotification(first.organization(), first.admin().getUser(), App.KAZAN);
            anUnreadNotification(first.organization(), first.admin().getUser(), App.KALKAN);

            // Act and Assert: each organization lists and counts only the member's own notification in it.
            mockMvc.perform(in(first, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, contains(ofFirst.toString())))
                    .andExpect(jsonPath(TOTAL).value(1));
            mockMvc.perform(in(second, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(IDS, contains(ofSecond.toString())))
                    .andExpect(jsonPath(TOTAL).value(1));
        }

        @Test
        @DisplayName("A person outside the organization is refused")
        void outsider_isRefused() throws Exception {
            // Arrange: a signed-in person without a membership.
            Tenant tenant = newTenant();

            // Act and Assert: the answer says they are not a member.
            mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(createUser()), null))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath(ERROR_CODE).value("ORG_SEC_001"));
        }

        @Test
        @DisplayName("A page of 2 and a page of 5 notifications by different people run the same number of statements")
        void pageOfTwoAndPageOfFive_runTheSameNumberOfStatements() throws Exception {
            // Arrange: five people caused one each, so a page of 5 is full and is counted like a page of 2.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            for (int index = 0; index < 5; index++) {
                insertNotification(tenant.organization(), member, App.KAZAN, null, UUID.randomUUID(),
                        createUser().getId(), NEWEST.minusSeconds(index));
            }
            // The first call warms the plan caches and the connection pool, as a running server has.
            countStatementsOfListing(tenant, member, 2);

            // Act: both pages are read.
            int statementsForTwo = countStatementsOfListing(tenant, member, 2);
            int statementsForFive = countStatementsOfListing(tenant, member, 5);

            // Assert: more people on the page cost no more statements.
            assertThat(statementsForFive).as("statements for 5 vs 2 notifications").isEqualTo(statementsForTwo);
        }

        @ParameterizedTest(name = "header {0} with \"{1}\" is {2}")
        @CsvSource({", '', GEN_API_007", "nope, '', ORG_API_001", "nope, '?amount=51', ORG_API_001"})
        @DisplayName("A missing or malformed organization header is refused, before an invalid amount is")
        void missingOrMalformedHeader_isRefusedFirst(String header, String query, String code) throws Exception {
            // Arrange: a signed-in member asks for the list, with the malformed header or without any.
            MockHttpServletRequestBuilder request = get(LIST_PATH + query).with(jwtOf(newTenant().member().getUser()));
            if (header != null) {
                request.header("X-Organization-ID", header);
            }

            // Act and Assert: the answer is about the header, whatever else is wrong.
            mockMvc.perform(request).andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR_CODE).value(code));
        }

        @Test
        @DisplayName("A read notification is shown with all its fields and the place of the page")
        void readNotification_isShownWithAllItsFields() throws Exception {
            // Arrange: the member has read a notification that Ada Lovelace caused.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID actorId = aPersonNamedAdaLovelace();
            UUID id = UUID.randomUUID();
            insertNotification(tenant.organization(), member, App.KALKAN, Timestamp.from(READ_AT), id, actorId, NEWEST);

            // Act and Assert
            mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    // The notification has these eight fields and no other.
                    .andExpect(jsonPath("$.data[0].length()").value(8))
                    .andExpect(jsonPath("$.data[0].id").value(id.toString()))
                    .andExpect(jsonPath("$.data[0].app").value("KALKAN"))
                    .andExpect(jsonPath("$.data[0].kind").value("MENTIONED"))
                    .andExpect(jsonPath("$.data[0].subject").value("Access policy"))
                    .andExpect(jsonPath("$.data[0].path").value("/pages/1"))
                    .andExpect(jsonPath("$.data[0].actor.length()").value(2))
                    .andExpect(jsonPath("$.data[0].actor.id").value(actorId.toString()))
                    .andExpect(jsonPath("$.data[0].actor.displayName").value("Ada Lovelace"))
                    .andExpect(jsonPath("$.data[0].createdAt").value(NEWEST.toString()))
                    .andExpect(jsonPath("$.data[0].readAt").value(READ_AT.toString()))
                    // It is the only one, on the first page of the default size.
                    .andExpect(jsonPath(TOTAL).value(1))
                    .andExpect(jsonPath("$.pagination.totalPages").value(1))
                    .andExpect(jsonPath("$.pagination.currentPage").value(1))
                    .andExpect(jsonPath("$.pagination.pageSize").value(25))
                    .andExpect(jsonPath("$.pagination.first").value(true))
                    .andExpect(jsonPath("$.pagination.last").value(true))
                    .andExpect(jsonPath("$.pagination.empty").value(false));
        }

        @Test
        @DisplayName("A missing actor, name or read time is sent as null, never left out")
        void missingValues_areSentAsNull() throws Exception {
            // Arrange
            // The newest notification was caused by the system, the next by a person who has no name.
            Tenant tenant = newTenant();
            User member = tenant.member().getUser();
            UUID nameless = createUser().getId();
            aNotificationOf(tenant, member, App.KAZAN, null, NEWEST);
            insertNotification(tenant.organization(), member, App.KAZAN, null, UUID.randomUUID(), nameless,
                    NEWEST.minusSeconds(1));
            // The oldest was caused by a person with a name whose account has been deleted since.
            UUID deleted = aPersonNamedAdaLovelace();
            insertNotification(tenant.organization(), member, App.KAZAN, null, UUID.randomUUID(), deleted,
                    NEWEST.minusSeconds(2));
            jdbcTemplate.update("UPDATE shrine.users SET deleted = TRUE WHERE id = ?", deleted);

            // Act: the member opens the list.
            ResultActions answer = mockMvc.perform(in(tenant, get(LIST_PATH), jwtOf(member), null))
                    .andExpect(status().isOk())
                    // A person without a name to show is still known by their id.
                    .andExpect(jsonPath("$.data[1].actor.id").value(nameless.toString()))
                    .andExpect(jsonPath("$.data[2].actor.id").value(deleted.toString()));

            // Assert: every value that is missing is present as null.
            for (String missing : List.of("$.data[0].actor", "$.data[0].readAt", "$.data[1].actor.displayName",
                    "$.data[2].actor.displayName")) {
                answer.andExpect(jsonPath(missing).hasJsonPath()).andExpect(jsonPath(missing).value(nullValue()));
            }
        }
    }

    @Nested
    @DisplayName("GET /inbox/notifications/unread-count")
    class CountUnread {

        @Test
        @DisplayName("A guest counts the apps open to guests, not Skills or Otak, even when every app is granted")
        void guestWithEveryAppGranted_countsOnlyTheAppsOpenToGuests() throws Exception {
            // Arrange
            // A guest belongs to an organization that grants every app to everyone.
            Tenant tenant = newTenant();
            User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST)
                    .getUser();
            // One unread notification waits in each app.
            anUnreadNotification(tenant.organization(), guest, App.KAZAN);
            anUnreadNotification(tenant.organization(), guest, App.KALKAN);
            anUnreadNotification(tenant.organization(), guest, App.SKILLS);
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
            anUnreadNotification(tenant.organization(), member, App.SKILLS);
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

    // Lists the first page of the given size, which must be full, and counts the statements that took.
    private int countStatementsOfListing(Tenant tenant, User member, int amount) throws Exception {
        return RequestStatements.ranBy(() ->
                mockMvc.perform(in(tenant, get(LIST_PATH).param("amount", String.valueOf(amount)), jwtOf(member), null))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.length()").value(amount))).size();
    }

    // A person with a first and a last name in their profile.
    private UUID aPersonNamedAdaLovelace() {
        UUID personId = createUser().getId();
        jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Ada', last_name = 'Lovelace' WHERE id = ?",
                personId);
        return personId;
    }

    // A new id with the given first digit; the rest is random, because all tests share one database.
    private static UUID anIdStartingWith(String firstDigit) {
        return UUID.fromString(firstDigit + UUID.randomUUID().toString().substring(1));
    }

    // A notification the system wrote at the given time; it is unread when it has no read time.
    private UUID aNotificationOf(Tenant tenant, User recipient, App app, Timestamp readAt, Instant createdAt) {
        UUID id = UUID.randomUUID();
        insertNotification(tenant.organization(), recipient, app, readAt, id, null, createdAt);
        return id;
    }

    // A notification of the app that the recipient has not read yet.
    private void anUnreadNotification(Organization organization, User recipient, App app) {
        insertNotification(organization, recipient, app, null);
    }

    // A notification of the app that the recipient has read.
    private void aReadNotification(Organization organization, User recipient, App app) {
        insertNotification(organization, recipient, app, Timestamp.from(READ_AT));
    }

    // A notification the system wrote just now.
    private void insertNotification(Organization organization, User recipient, App app, Timestamp readAt) {
        insertNotification(organization, recipient, app, readAt, UUID.randomUUID(), null, Instant.now());
    }

    // Nothing writes notifications through the application here, so the row goes straight into the table.
    private void insertNotification(Organization organization, User recipient, App app, Timestamp readAt, UUID id,
                                    UUID actorId, Instant createdAt) {
        jdbcTemplate.update("""
                INSERT INTO shrine.inbox_notifications
                    (id, organization_id, recipient_id, actor_id, app, kind, subject, path, read_at, created_at)
                VALUES (?, ?, ?, ?, CAST(? AS shrine_inbox_notification_app_enum),
                        CAST(? AS shrine_inbox_notification_kind_enum), ?, ?, ?, ?)
                """, id, organization.getId(), recipient.getId(), actorId, app.name(),
                InboxNotificationKind.MENTIONED.name(), "Access policy", "/pages/1", readAt, Timestamp.from(createdAt));
    }
}
