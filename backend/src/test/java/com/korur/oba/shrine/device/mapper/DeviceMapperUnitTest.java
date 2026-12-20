package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Unit tests of {@link DeviceMapper}: the list rows, the owner response and the audit values of an owner
 * change.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping a managed Mac")
class DeviceMapperUnitTest {

    // The person who owns the Mac.
    private final UUID ownerUserId = UUID.randomUUID();

    // Answers the owner.
    @Mock
    private UserQueryService userQueryService;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The mapper under test.
    private DeviceMapper mapper;

    /**
     * Purpose:
     * Builds the mapper over the mocked lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        mapper = new DeviceMapper(userQueryService, loggingService);
    }

    /**
     * Purpose:
     * A device with an owner and a reported owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the device
     */
    private Device anOwnedDevice() {
        return Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID()).serialNumber("C02TEST0001")
                .ownerUserId(ownerUserId).suggestedOwnerEmail("reported@example.com").build();
    }

    /**
     * Purpose:
     * The rows of the device list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toListResponses")
    class ToListResponses {

        /**
         * Purpose:
         * Every field of a row is filled from the device and its owner's user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Fills every field of a row from the device and its owner")
        void ownedDevice_fillsEveryField() {
            // Arrange
            Instant lastCheckIn = Instant.parse("2026-12-20T09:15:00Z");
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02TEST0001").name("Ayse's MacBook").model("Mac14,2").osVersion("15.2")
                    .ownerUserId(ownerUserId).suggestedOwnerEmail("reported@example.com")
                    .status(DeviceStatus.ENROLLED).lastCheckInAt(lastCheckIn).build();
            User owner = User.builder().id(ownerUserId).email("owner@example.com")
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(List.of(owner));

            // Act
            List<DeviceListResponse> rows = mapper.toListResponses(List.of(device));

            // Assert
            assertThat(rows).hasSize(1);
            DeviceListResponse row = rows.getFirst();
            assertThat(row.id()).isEqualTo(device.getId());
            assertThat(row.serialNumber()).isEqualTo("C02TEST0001");
            assertThat(row.name()).isEqualTo("Ayse's MacBook");
            assertThat(row.model()).isEqualTo("Mac14,2");
            assertThat(row.osVersion()).isEqualTo("15.2");
            assertThat(row.suggestedOwnerEmail()).isEqualTo("reported@example.com");
            assertThat(row.status()).isEqualTo(DeviceStatus.ENROLLED);
            assertThat(row.lastCheckInAt()).isEqualTo(lastCheckIn);
            assertThat(row.owner().id()).isEqualTo(ownerUserId);
            assertThat(row.owner().firstName()).isEqualTo("Ayse");
            assertThat(row.owner().lastName()).isEqualTo("Yilmaz");
            assertThat(row.owner().email()).isEqualTo("owner@example.com");
        }

        /**
         * Purpose:
         * The owners of a page are read in one lookup, each once, and the rows keep the page order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Reads the owners of a page in one lookup and keeps the page order")
        void pageWithSharedOwner_readsOwnersOnce() {
            // Arrange
            UUID goneUserId = UUID.randomUUID();
            Device first = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0001")
                    .ownerUserId(ownerUserId).build();
            Device unowned = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0002").build();
            Device second = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0003")
                    .ownerUserId(ownerUserId).build();
            Device goneOwner = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0004")
                    .ownerUserId(goneUserId).build();
            User owner = User.builder().id(ownerUserId).email("owner@example.com").build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId, goneUserId))).thenReturn(List.of(owner));

            // Act
            List<DeviceListResponse> rows = mapper.toListResponses(List.of(first, unowned, second, goneOwner));

            // Assert: one lookup for every owner on the page.
            verify(userQueryService).getUserEntitiesByIds(List.of(ownerUserId, goneUserId));
            // Assert: rows in page order, a shared owner on both, none on the unowned Mac, the id of a gone user.
            assertThat(rows).extracting(DeviceListResponse::serialNumber)
                    .containsExactly("C02TEST0001", "C02TEST0002", "C02TEST0003", "C02TEST0004");
            assertThat(rows.get(0).owner().email()).isEqualTo("owner@example.com");
            assertThat(rows.get(1).owner()).isNull();
            assertThat(rows.get(2).owner().email()).isEqualTo("owner@example.com");
            assertThat(rows.get(3).owner().id()).isEqualTo(goneUserId);
            assertThat(rows.get(3).owner().email()).isNull();
        }

        /**
         * Purpose:
         * An empty page maps to no rows and looks no user up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An empty page has no rows and looks no user up")
        void emptyPage_hasNoRows() {
            // Act
            List<DeviceListResponse> rows = mapper.toListResponses(new ArrayList<>());

            // Assert
            assertThat(rows).isEmpty();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * The owner response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toOwnerResponse")
    class ToOwnerResponse {

        /**
         * Purpose:
         * Every field is filled from the device and its owner's user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Fills the device, its owner and the reported owner")
        void ownedDevice_fillsEveryField() {
            // Arrange
            Device device = anOwnedDevice();
            User owner = User.builder().id(ownerUserId).email("owner@example.com")
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(List.of(owner));

            // Act
            DeviceOwnerResponse response = mapper.toOwnerResponse(device);

            // Assert
            assertThat(response.deviceId()).isEqualTo(device.getId());
            assertThat(response.serialNumber()).isEqualTo("C02TEST0001");
            assertThat(response.suggestedOwnerEmail()).isEqualTo("reported@example.com");
            assertThat(response.owner().id()).isEqualTo(ownerUserId);
            assertThat(response.owner().firstName()).isEqualTo("Ayse");
            assertThat(response.owner().lastName()).isEqualTo("Yilmaz");
            assertThat(response.owner().email()).isEqualTo("owner@example.com");
        }

        /**
         * Purpose:
         * An owner whose user no longer exists keeps the id without names.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An owner whose user is gone keeps the id without names")
        void goneOwner_keepsIdOnly() {
            // Arrange
            Device device = anOwnedDevice();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(new ArrayList<>());

            // Act
            DeviceOwnerResponse response = mapper.toOwnerResponse(device);

            // Assert
            assertThat(response.owner().id()).isEqualTo(ownerUserId);
            assertThat(response.owner().email()).isNull();
            assertThat(response.owner().firstName()).isNull();
        }

        /**
         * Purpose:
         * A device without an owner has none in the response, and no user is looked up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device without an owner has no owner")
        void unownedDevice_hasNoOwner() {
            // Arrange
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0002").build();

            // Act
            DeviceOwnerResponse response = mapper.toOwnerResponse(device);

            // Assert
            assertThat(response.owner()).isNull();
            assertThat(response.suggestedOwnerEmail()).isNull();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * The audit values of an owner change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toOwnerAuditValues")
    class ToOwnerAuditValues {

        /**
         * Purpose:
         * The values name the serial and the owner, never the reported email.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Names the serial and the owner, never the reported email")
        void ownedDevice_namesSerialAndOwner() {
            // Arrange
            Device device = anOwnedDevice();

            // Act
            Map<String, Object> values = mapper.toOwnerAuditValues(device);

            // Assert
            assertThat(values).containsExactly(
                    Map.entry(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, "C02TEST0001"),
                    Map.entry(DeviceConstant.AUDIT_FIELD_OWNER_USER_ID, ownerUserId));
        }
    }
}
