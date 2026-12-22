package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;

@DisplayName("Values worked out from a device")
class DeviceHelperUnitTest {

    private static final String SERIAL = "C02TEST0001";

    private final DeviceHelper helper = new DeviceHelper();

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
}
