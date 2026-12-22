package com.korur.oba.connect.inbox.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Checks the order in which {@link InboxNotificationQueryRequest} asks for a member's notifications.
 *
 * Bigger picture:
 * The order must be the same for every request and must never leave two rows tied, or a notification could
 * repeat or go missing between two pages.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class InboxNotificationQueryRequestUnitTest {

    private static final Sort NEWEST_FIRST_THEN_ID = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

    @Nested
    @DisplayName("Ordering the notifications of a member")
    class ToSort {

        @Test
        @DisplayName("Notifications come newest first, and those of the same moment come in id order")
        void noSortRequested_sortsNewestFirstThenById() {
            // Arrange: the member asks for no order.
            InboxNotificationQueryRequest request = new InboxNotificationQueryRequest();

            // Act: the order of the list is decided.
            Sort sort = request.toSort();

            // Assert: the newest comes first and the id settles a tie.
            assertThat(sort).isEqualTo(NEWEST_FIRST_THEN_ID);
        }

        @ParameterizedTest(name = "sortBy: {0}")
        @ValueSource(strings = {"subject", "createdAt"})
        @DisplayName("A requested order changes nothing")
        void sortRequested_keepsTheFixedOrder(String sortBy) {
            // Arrange: the member asks for a real field of the notification, in ascending order.
            InboxNotificationQueryRequest request = new InboxNotificationQueryRequest();
            request.setSortBy(sortBy);
            request.setSortDirection("asc");

            // Act: the order of the list is decided.
            Sort sort = request.toSort();

            // Assert: the list keeps its own order.
            assertThat(sort).isEqualTo(NEWEST_FIRST_THEN_ID);
        }
    }
}
