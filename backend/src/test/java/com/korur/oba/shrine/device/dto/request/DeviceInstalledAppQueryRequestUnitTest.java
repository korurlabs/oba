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
 * Unit tests of {@link DeviceInstalledAppQueryRequest}: the sort of a Mac's installed apps, which always
 * ends with the id so apps with equal values keep one order across pages.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@DisplayName("Sorting a Mac's installed apps")
class DeviceInstalledAppQueryRequestUnitTest {

    /**
     * Purpose:
     * The sort built from sortBy and sortDirection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("toSort")
    class ToSort {

        @Test
        @DisplayName("Without a sortBy, sorts by name then by id")
        void noSortBy_sortsByNameThenId() {
            // Arrange
            DeviceInstalledAppQueryRequest request = new DeviceInstalledAppQueryRequest();

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
        }

        @Test
        @DisplayName("Version descending sorts by it, then by id")
        void versionDesc_sortsByItThenId() {
            // Arrange
            DeviceInstalledAppQueryRequest request = new DeviceInstalledAppQueryRequest();
            request.setSortBy("version");
            request.setSortDirection("desc");

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.desc("version"), Sort.Order.asc("id")));
        }

        @Test
        @DisplayName("A field the list does not offer, such as the organization, sorts by name then by id")
        void notOfferedField_sortsByDefault() {
            // Arrange
            DeviceInstalledAppQueryRequest request = new DeviceInstalledAppQueryRequest();
            request.setSortBy("organizationId");

            // Act
            Sort sort = request.toSort();

            // Assert
            assertThat(sort).isEqualTo(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
        }
    }
}
