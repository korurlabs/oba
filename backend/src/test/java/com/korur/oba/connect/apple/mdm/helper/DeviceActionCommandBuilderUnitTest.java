package com.korur.oba.connect.apple.mdm.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import com.dd.plist.NSDictionary;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The DeviceLock and EraseDevice Command dictionaries and the PIN they carry.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Lock and erase command builder")
class DeviceActionCommandBuilderUnitTest {

    @Mock
    private LoggingService loggingService;

    private DeviceActionCommandBuilder builder;

    @BeforeEach
    void setUp() {
        builder = new DeviceActionCommandBuilder(loggingService);
    }

    @Nested
    @DisplayName("generatePin")
    class GeneratePin {

        @Test
        @DisplayName("A PIN is six digits and differs between calls")
        void pins_areSixDigitsAndVary() {
            // Act: draw many PINs.
            Set<String> pins = new HashSet<>();
            for (int draw = 0; draw < 50; draw++) {
                pins.add(builder.generatePin());
            }

            // Assert: each is six digits, and they are not all the same.
            for (String pin : pins) {
                assertThat(pin).matches("[0-9]{6}");
            }
            assertThat(pins.size()).isGreaterThan(1);
        }
    }

    @Nested
    @DisplayName("buildDeviceLock")
    class BuildDeviceLock {

        @Test
        @DisplayName("The DeviceLock carries the PIN and the message, escaped, and neither is logged")
        void lock_carriesPinAndEscapedMessage() throws Exception {
            // Act: build a lock whose message holds markup and a CDATA end marker.
            String plist = builder.buildDeviceLock("482913", "Return to <Korur> ]]><b/> & call");

            // Assert: the plist reads back with the same values.
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("DeviceLock");
            assertThat(command.objectForKey("PIN").toString()).isEqualTo("482913");
            assertThat(command.objectForKey("Message").toString()).isEqualTo("Return to <Korur> ]]><b/> & call");
            assertThat(command.count()).isEqualTo(3);
            // The PIN and the message never reach a log line.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain("482913").doesNotContain("Korur");
                }
            }
        }

        @Test
        @DisplayName("A lock without a message leaves the Message key out")
        void noMessage_leavesMessageOut() throws Exception {
            // Act
            String plist = builder.buildDeviceLock("482913", null);

            // Assert
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.containsKey("Message")).isFalse();
        }
    }

    @Nested
    @DisplayName("buildEraseDevice")
    class BuildEraseDevice {

        @Test
        @DisplayName("The EraseDevice carries the PIN")
        void erase_carriesPin() throws Exception {
            // Act
            String plist = builder.buildEraseDevice("104857");

            // Assert
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("EraseDevice");
            assertThat(command.objectForKey("PIN").toString()).isEqualTo("104857");
        }
    }
}
