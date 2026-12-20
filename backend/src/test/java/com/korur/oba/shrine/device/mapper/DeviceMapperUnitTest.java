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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Unit tests of {@link DeviceMapper}: the owner response and the audit values of an owner change.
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
