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
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The DeviceLock and EraseDevice Command dictionaries, stored without a PIN, the PIN drawn for them, the
 * RemoveProfile Command dictionary and the RotateFileVaultKey Command dictionary.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device command builder")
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
        @DisplayName("The DeviceLock carries the message, escaped, never a PIN, and the message is not logged")
        void lock_carriesEscapedMessageWithoutPin() throws Exception {
            // Act: build a lock whose message holds markup and a CDATA end marker.
            String plist = builder.buildDeviceLock("Return to <Korur> ]]><b/> & call");

            // Assert: the plist reads back with the same values.
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("DeviceLock");
            assertThat(command.containsKey("PIN")).isFalse();
            assertThat(command.objectForKey("Message").toString()).isEqualTo("Return to <Korur> ]]><b/> & call");
            assertThat(command.count()).isEqualTo(2);
            // The message never reaches a log line.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain("Korur");
                }
            }
        }

        @Test
        @DisplayName("A lock without a message leaves the Message key out")
        void noMessage_leavesMessageOut() throws Exception {
            // Act
            String plist = builder.buildDeviceLock(null);

            // Assert
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.containsKey("Message")).isFalse();
        }
    }

    @Nested
    @DisplayName("buildEraseDevice")
    class BuildEraseDevice {

        @Test
        @DisplayName("The EraseDevice is stored without a PIN")
        void erase_carriesNoPin() throws Exception {
            // Act
            String plist = builder.buildEraseDevice();

            // Assert
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("EraseDevice");
            assertThat(command.containsKey("PIN")).isFalse();
        }
    }

    @Nested
    @DisplayName("buildDeclarativeManagement")
    class BuildDeclarativeManagement {

        @Test
        @DisplayName("The DeclarativeManagement carries no tokens, so the Mac reads the current ones when it runs it")
        void declarativeManagement_carriesNoData() throws Exception {
            // Act
            String plist = builder.buildDeclarativeManagement();

            // Assert
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("DeclarativeManagement");
            assertThat(command.containsKey("Data")).isFalse();
        }
    }

    @Nested
    @DisplayName("buildRemoveProfile")
    class BuildRemoveProfile {

        @Test
        @DisplayName("A RemoveProfile names the profile the Mac removes by its identifier")
        void profileIdentifier_isNamedInRemoveProfile() throws Exception {
            // Arrange: the identifier of the profile to remove.
            String profileIdentifier = "com.korur.ulak.passcode";

            // Act: build the command.
            String plist = builder.buildRemoveProfile(profileIdentifier);

            // Assert: the Mac reads a RemoveProfile of that profile and nothing else.
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("RemoveProfile");
            assertThat(command.objectForKey("Identifier").toString()).isEqualTo(profileIdentifier);
            assertThat(command.count()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("buildRotateFileVaultKey")
    class BuildRotateFileVaultKey {

        @Test
        @DisplayName("A RotateFileVaultKey replaces the personal key, unlocks with the current key and asks for "
                + "the new key encrypted to the escrow certificate, and the key is not logged")
        void rotation_unlocksWithCurrentKeyAndRepliesToEscrow() throws Exception {
            // Arrange: the Mac's current key and the bytes of the escrow certificate.
            String currentRecoveryKey = "AAAA-BBBB-CCCC-DDDD-EEEE-FFFF";
            byte[] escrowCertificate = "escrow-certificate-der".getBytes(StandardCharsets.UTF_8);

            // Act: build the command.
            String plist = builder.buildRotateFileVaultKey(currentRecoveryKey, escrowCertificate);

            // Assert: the Mac reads Apple's documented keys and nothing else.
            NSDictionary command = (NSDictionary) PropertyListParser.parse(plist.getBytes(StandardCharsets.UTF_8));
            assertThat(command.objectForKey("RequestType").toString()).isEqualTo("RotateFileVaultKey");
            assertThat(command.objectForKey("KeyType").toString()).isEqualTo("personal");
            NSDictionary fileVaultUnlock = (NSDictionary) command.objectForKey("FileVaultUnlock");
            assertThat(fileVaultUnlock.objectForKey("Password").toString()).isEqualTo(currentRecoveryKey);
            assertThat(fileVaultUnlock.count()).isEqualTo(1);
            NSData replyCertificate = (NSData) command.objectForKey("ReplyEncryptionCertificate");
            assertThat(replyCertificate.bytes()).isEqualTo(escrowCertificate);
            assertThat(command.count()).isEqualTo(4);
            // Assert: the current key never reaches a log line.
            for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    assertThat(String.valueOf(argument)).doesNotContain(currentRecoveryKey);
                }
            }
        }
    }
}
