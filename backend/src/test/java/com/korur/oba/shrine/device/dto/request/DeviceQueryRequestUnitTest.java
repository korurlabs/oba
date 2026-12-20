package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Unit tests of {@link DeviceQueryRequest}: the sort of the device list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Sorting the device list")
class DeviceQueryRequestUnitTest {

    /**
     * Purpose:
     * The sort built from sortBy and sortDirection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toSort")
    class ToSort {

        /**
         * Purpose:
         * Without a sortBy the list is by serial number, then id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Without a sortBy, sorts by serial number then id")
        void noSortBy_sortsBySerialNumber() {
            // Arrange
            DeviceQueryRequest request = new DeviceQueryRequest();

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("serialNumber"), Sort.Order.asc("id")));
        }

        /**
         * Purpose:
         * An offered field sorts in the requested direction, then by id.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Last check-in descending sorts by it, then id")
        void lastCheckInDesc_sortsByIt() {
            // Arrange
            DeviceQueryRequest request = new DeviceQueryRequest();
            request.setSortBy("lastCheckInAt");
            request.setSortDirection("desc");

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("lastCheckInAt"), Sort.Order.asc("id")));
        }

        /**
         * Purpose:
         * A field of the entity the list does not offer falls back to the default.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A field the list does not offer sorts by serial number")
        void notOfferedField_sortsByDefault() {
            // Arrange
            DeviceQueryRequest request = new DeviceQueryRequest();
            request.setSortBy("suggestedOwnerEmail");

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("serialNumber"), Sort.Order.asc("id")));
        }
    }
}
