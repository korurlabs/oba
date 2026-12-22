package com.korur.oba.connect.inbox.specification;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.request.InboxNotificationQueryRequest;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Checks which conditions {@link InboxNotificationSpecification} puts on an inbox query.
 *
 * Bigger picture:
 * These conditions keep one person's notifications from another person, another organization and apps the
 * person cannot open. The Criteria API is mocked, so the tests check that every condition is part of the
 * query, not what the database answers.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
class InboxNotificationSpecificationUnitTest {

    private final UUID notificationId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private final UUID recipientId = UUID.randomUUID();

    private Root<InboxNotification> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;
    private Path<Object> appPath;
    private Predicate inOrganization;
    private Predicate forRecipient;
    private Predicate unread;
    private Predicate read;
    private Predicate withId;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
        appPath = mock(Path.class);
        inOrganization = mock(Predicate.class);
        forRecipient = mock(Predicate.class);
        unread = mock(Predicate.class);
        read = mock(Predicate.class);
        withId = mock(Predicate.class);
        Path<Object> organizationPath = mock(Path.class);
        Path<Object> recipientPath = mock(Path.class);
        Path<Object> readAtPath = mock(Path.class);
        Path<Object> idPath = mock(Path.class);
        when(root.get(InboxConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        when(root.get(InboxConstant.FIELD_RECIPIENT_ID)).thenReturn(recipientPath);
        when(root.get(InboxConstant.FIELD_APP)).thenReturn(appPath);
        when(root.get(InboxConstant.FIELD_READ_AT)).thenReturn(readAtPath);
        when(root.get(InboxConstant.FIELD_ID)).thenReturn(idPath);
        // Each condition exists only for its own property and value; any other combination gives null.
        when(cb.equal(organizationPath, organizationId)).thenReturn(inOrganization);
        when(cb.equal(recipientPath, recipientId)).thenReturn(forRecipient);
        when(cb.isNull(readAtPath)).thenReturn(unread);
        when(cb.isNotNull(readAtPath)).thenReturn(read);
        when(cb.equal(idPath, notificationId)).thenReturn(withId);
    }

    @Nested
    @DisplayName("Selecting the unread notifications a member may see")
    class UnreadVisibleTo {

        @Test
        @DisplayName("Only unread notifications of the member, in the organization and from an accessible app, are kept")
        void accessibleApps_keepsOwnUnreadNotificationsOfThoseApps() {
            // Arrange
            // The member can open two apps.
            List<App> accessibleApps = List.of(App.KAZAN, App.KALKAN);
            Predicate fromAccessibleApp = mock(Predicate.class);
            when(appPath.in(accessibleApps)).thenReturn(fromAccessibleApp);
            // Organization, recipient and app must hold together, and the notification must be unread as well.
            Predicate visible = mock(Predicate.class);
            Predicate visibleAndUnread = mock(Predicate.class);
            when(cb.and(inOrganization, forRecipient, fromAccessibleApp)).thenReturn(visible);
            when(cb.and(visible, unread)).thenReturn(visibleAndUnread);

            // Act: the unread notifications of the member are selected.
            Predicate selection = InboxNotificationSpecification
                    .unreadVisibleTo(organizationId, recipientId, accessibleApps)
                    .toPredicate(root, query, cb);

            // Assert: the selection requires all four conditions.
            assertThat(selection).isSameAs(visibleAndUnread);
            // The match-nothing condition is not used for a member with apps.
            verify(cb, never()).disjunction();
        }

        @ParameterizedTest(name = "accessible apps: {0}")
        @NullAndEmptySource
        @DisplayName("A member who can open no app sees no notification")
        void noAccessibleApp_matchesNothing(List<App> accessibleApps) {
            // Arrange
            // The match-nothing condition takes the place of the app condition.
            Predicate nothing = mock(Predicate.class);
            when(cb.disjunction()).thenReturn(nothing);
            Predicate visible = mock(Predicate.class);
            Predicate visibleAndUnread = mock(Predicate.class);
            when(cb.and(inOrganization, forRecipient, nothing)).thenReturn(visible);
            when(cb.and(visible, unread)).thenReturn(visibleAndUnread);

            // Act: the unread notifications of the member are selected.
            Predicate selection = InboxNotificationSpecification
                    .unreadVisibleTo(organizationId, recipientId, accessibleApps)
                    .toPredicate(root, query, cb);

            // Assert: the selection requires the condition that no row meets.
            assertThat(selection).isSameAs(visibleAndUnread);
            // No app is compared, so an empty list never reaches the database.
            verify(appPath, never()).in(anyCollection());
        }
    }

    @Nested
    @DisplayName("Filtering the list of notifications a member may see")
    class FilterBy {

        private Predicate everyNotification;
        private Predicate visible;

        @BeforeEach
        void setUpConditions() {
            everyNotification = mock(Predicate.class);
            visible = mock(Predicate.class);
            when(cb.conjunction()).thenReturn(everyNotification);
        }

        @ParameterizedTest(name = "unread: {0}, app: {1}")
        @CsvSource({
                ",      ,       EVERY,  EVERY",
                "true,  ,       UNREAD, EVERY",
                "false, ,       READ,   EVERY",
                ",      KAZAN,  EVERY,  OF_APP",
                "true,  KAZAN,  UNREAD, OF_APP",
                "false, KAZAN,  READ,   OF_APP",
                ",      KALKAN, EVERY,  OF_APP",
        })
        @DisplayName("Each filter narrows the visible notifications, alone and together, and an unset filter keeps all")
        void filters_narrowTheVisibleNotifications(
                Boolean unreadFilter, App appFilter, String expectedReadState, String expectedApp) {
            // Arrange
            // The member can open Kazan but not Kalkan.
            List<App> accessibleApps = List.of(App.KAZAN);
            Predicate fromAccessibleApp = mock(Predicate.class);
            when(appPath.in(accessibleApps)).thenReturn(fromAccessibleApp);
            when(cb.and(inOrganization, forRecipient, fromAccessibleApp)).thenReturn(visible);
            // The app filter compares with the requested app.
            Predicate ofRequestedApp = mock(Predicate.class);
            when(cb.equal(appPath, appFilter)).thenReturn(ofRequestedApp);
            // The visibility rule, the read state and the app must hold together.
            Map<String, Predicate> conditions = Map.of(
                    "EVERY", everyNotification, "UNREAD", unread, "READ", read, "OF_APP", ofRequestedApp);
            Predicate visibleInReadState = mock(Predicate.class);
            Predicate expectedSelection = mock(Predicate.class);
            when(cb.and(visible, conditions.get(expectedReadState))).thenReturn(visibleInReadState);
            when(cb.and(visibleInReadState, conditions.get(expectedApp))).thenReturn(expectedSelection);
            InboxNotificationQueryRequest request = listRequest(unreadFilter, appFilter);

            // Act: the list of the member is filtered.
            Predicate selection = InboxNotificationSpecification
                    .filterBy(organizationId, recipientId, accessibleApps, request)
                    .toPredicate(root, query, cb);

            // Assert: the selection requires the visibility rule and the condition of each filter.
            assertThat(selection).isSameAs(expectedSelection);
        }

        @ParameterizedTest(name = "accessible apps: {0}")
        @NullAndEmptySource
        @DisplayName("A member who can open no app sees an empty list")
        void noAccessibleApp_matchesNothing(List<App> accessibleApps) {
            // Arrange
            // The match-nothing condition takes the place of the app condition, and no filter is set.
            Predicate nothing = mock(Predicate.class);
            when(cb.disjunction()).thenReturn(nothing);
            when(cb.and(inOrganization, forRecipient, nothing)).thenReturn(visible);
            Predicate visibleInReadState = mock(Predicate.class);
            Predicate expectedSelection = mock(Predicate.class);
            when(cb.and(visible, everyNotification)).thenReturn(visibleInReadState);
            when(cb.and(visibleInReadState, everyNotification)).thenReturn(expectedSelection);
            InboxNotificationQueryRequest request = listRequest(null, null);

            // Act: the list of the member is filtered.
            Predicate selection = InboxNotificationSpecification
                    .filterBy(organizationId, recipientId, accessibleApps, request)
                    .toPredicate(root, query, cb);

            // Assert: the selection requires the condition that no row meets.
            assertThat(selection).isSameAs(expectedSelection);
            // No app is compared, so an empty list never reaches the database.
            verify(appPath, never()).in(anyCollection());
        }

        @ParameterizedTest(name = "accessible apps: {0}")
        @NullAndEmptySource
        @DisplayName("Asking for an app does not open it to a member who can open no app")
        void noAccessibleAppWithAppFilter_matchesNothing(List<App> accessibleApps) {
            // Arrange
            // The match-nothing condition stays in place beside the requested app.
            Predicate nothing = mock(Predicate.class);
            when(cb.disjunction()).thenReturn(nothing);
            when(cb.and(inOrganization, forRecipient, nothing)).thenReturn(visible);
            Predicate ofRequestedApp = mock(Predicate.class);
            when(cb.equal(appPath, App.KAZAN)).thenReturn(ofRequestedApp);
            Predicate visibleInReadState = mock(Predicate.class);
            Predicate expectedSelection = mock(Predicate.class);
            when(cb.and(visible, everyNotification)).thenReturn(visibleInReadState);
            when(cb.and(visibleInReadState, ofRequestedApp)).thenReturn(expectedSelection);
            InboxNotificationQueryRequest request = listRequest(null, App.KAZAN);

            // Act: the list of the member is filtered by the app.
            Predicate selection = InboxNotificationSpecification
                    .filterBy(organizationId, recipientId, accessibleApps, request)
                    .toPredicate(root, query, cb);

            // Assert: the selection still requires the condition that no row meets.
            assertThat(selection).isSameAs(expectedSelection);
        }

        // A list request with these filters; null leaves a filter unset.
        private InboxNotificationQueryRequest listRequest(Boolean unreadFilter, App appFilter) {
            InboxNotificationQueryRequest request = new InboxNotificationQueryRequest();
            request.setUnread(unreadFilter);
            request.setApp(appFilter);
            return request;
        }
    }

    @Nested
    @DisplayName("Selecting one notification a member may see")
    class VisibleById {

        @Test
        @DisplayName("A notification is found by its id only when the member may see it")
        void visibleNotification_needsTheIdAndTheVisibilityRule() {
            // Arrange
            // The member can open one app.
            List<App> accessibleApps = List.of(App.KAZAN);
            Predicate fromAccessibleApp = mock(Predicate.class);
            when(appPath.in(accessibleApps)).thenReturn(fromAccessibleApp);
            // Organization, recipient and app must hold together, and the id must match as well.
            Predicate visible = mock(Predicate.class);
            Predicate visibleWithId = mock(Predicate.class);
            when(cb.and(inOrganization, forRecipient, fromAccessibleApp)).thenReturn(visible);
            when(cb.and(visible, withId)).thenReturn(visibleWithId);

            // Act: the notification is selected by its id.
            Predicate selection = InboxNotificationSpecification
                    .visibleById(notificationId, organizationId, recipientId, accessibleApps)
                    .toPredicate(root, query, cb);

            // Assert: the selection requires the visibility rule and the id.
            assertThat(selection).isSameAs(visibleWithId);
        }

        @ParameterizedTest(name = "accessible apps: {0}")
        @NullAndEmptySource
        @DisplayName("A member who can open no app finds no notification, even by its id")
        void noAccessibleApp_matchesNothing(List<App> accessibleApps) {
            // Arrange
            // The match-nothing condition takes the place of the app condition.
            Predicate nothing = mock(Predicate.class);
            when(cb.disjunction()).thenReturn(nothing);
            Predicate visible = mock(Predicate.class);
            Predicate visibleWithId = mock(Predicate.class);
            when(cb.and(inOrganization, forRecipient, nothing)).thenReturn(visible);
            when(cb.and(visible, withId)).thenReturn(visibleWithId);

            // Act: the notification is selected by its id.
            Predicate selection = InboxNotificationSpecification
                    .visibleById(notificationId, organizationId, recipientId, accessibleApps)
                    .toPredicate(root, query, cb);

            // Assert: the selection requires the condition that no row meets.
            assertThat(selection).isSameAs(visibleWithId);
        }
    }
}
