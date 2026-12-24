package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;

@DisplayName("Values worked out from a device")
class DeviceHelperUnitTest {

    private static final String SERIAL = "C02TEST0001";

    private final DeviceHelper helper = new DeviceHelper(mock(LoggingService.class));

    @Nested
    @DisplayName("selectDisplayName")
    class SelectDisplayName {

        @Test
        @DisplayName("A Mac that reported a name is shown by that name")
        void reportedName_returnsName() {
            // Arrange: a Mac that reported its name.
            Device device = Device.builder().serialNumber(SERIAL).name("Finance MacBook").build();

            // Act: select the name to show.
            String displayName = helper.selectDisplayName(device);

            // Assert: the reported name is shown.
            assertThat(displayName).isEqualTo("Finance MacBook");
        }

        @Test
        @DisplayName("A Mac that never reported a name is shown by its serial")
        void noReportedName_returnsSerial() {
            // Arrange: a Mac without a reported name.
            Device device = Device.builder().serialNumber(SERIAL).name(null).build();

            // Act: select the name to show.
            String displayName = helper.selectDisplayName(device);

            // Assert: the serial is shown.
            assertThat(displayName).isEqualTo(SERIAL);
        }
    }

    @Nested
    @DisplayName("Flagging an encrypted Mac whose recovery key Ulak does not hold")
    class IsFileVaultKeyMissing {

        @Test
        @DisplayName("FileVault on without an escrowed key is flagged")
        void fileVaultOnWithoutKey_isMissing() {
            // Arrange: a Mac encrypted before enrollment, so Ulak holds no key for it.
            DeviceInventory securityInfo = aSecurityInfo(true);

            // Act: judge the Mac without an escrowed key.
            Boolean fileVaultKeyMissing = helper.isFileVaultKeyMissing(securityInfo, false);

            // Assert: the Mac is flagged.
            assertThat(fileVaultKeyMissing).isTrue();
        }

        @Test
        @DisplayName("FileVault on with an escrowed key is not flagged")
        void fileVaultOnWithKey_isNotMissing() {
            // Arrange: an encrypted Mac whose key Ulak holds.
            DeviceInventory securityInfo = aSecurityInfo(true);

            // Act: judge the Mac with its key escrowed.
            Boolean fileVaultKeyMissing = helper.isFileVaultKeyMissing(securityInfo, true);

            // Assert: the Mac is not flagged.
            assertThat(fileVaultKeyMissing).isFalse();
        }

        @Test
        @DisplayName("FileVault off is not flagged, as there is no key to hold")
        void fileVaultOff_isNotMissing() {
            // Arrange: a Mac that reported FileVault off.
            DeviceInventory securityInfo = aSecurityInfo(false);

            // Act: judge the Mac without an escrowed key.
            Boolean fileVaultKeyMissing = helper.isFileVaultKeyMissing(securityInfo, false);

            // Assert: the Mac is not flagged.
            assertThat(fileVaultKeyMissing).isFalse();
        }

        @Test
        @DisplayName("A Mac without a SecurityInfo answer, or with a value that is no boolean, is unknown")
        void unreportedOrMalformed_isUnknown() {
            // Arrange: a SecurityInfo answer that holds FileVault as text.
            DeviceInventory malformed = DeviceInventory.builder().kind(DeviceInventoryKind.SECURITY_INFO)
                    .data(Map.of(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED, "yes")).build();

            // Act: judge a Mac that never answered and the one with the malformed answer.
            Boolean neverAnswered = helper.isFileVaultKeyMissing(null, false);
            Boolean malformedAnswer = helper.isFileVaultKeyMissing(malformed, false);

            // Assert: both stay unknown, so silence never reads as a missing key.
            assertThat(neverAnswered).isNull();
            assertThat(malformedAnswer).isNull();
        }
    }

    // A SecurityInfo answer that reports only whether FileVault is on.
    private static DeviceInventory aSecurityInfo(boolean fileVaultEnabled) {
        return DeviceInventory.builder().kind(DeviceInventoryKind.SECURITY_INFO)
                .data(Map.of(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED, fileVaultEnabled)).build();
    }
}
