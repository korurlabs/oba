package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationService;

/**
 * Purpose:
 * Pins how the macOS update declarations are stored: the target version and deadline from the effective
 * baseline, the deadline kept while the target stays, the subscriptions and the activation that applies both.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing the macOS update declarations")
class DeviceUpdateDeclarationServiceImplUnitTest {

    private static final String ENFORCEMENT_IDENTIFIER = "com.korur.ulak.update.enforcement";
    private static final String SUBSCRIPTIONS_IDENTIFIER = "com.korur.ulak.update.status-subscriptions";
    private static final String ACTIVATION_IDENTIFIER = "com.korur.ulak.update.activation";
    private static final String ENFORCEMENT_TYPE = "com.apple.configuration.softwareupdate.enforcement.specific";
    private static final String SUBSCRIPTIONS_TYPE = "com.apple.configuration.management.status-subscriptions";
    private static final String ACTIVATION_TYPE = "com.apple.activation.simple";

    // Late in the UTC day, so a deadline counted from another zone's day would show.
    private static final Instant NOW = Instant.parse("2026-12-22T23:30:00Z");

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    @Mock
    private DeviceDeclarationRepository deviceDeclarationRepository;

    @Mock
    private DeviceDeclarationService deviceDeclarationService;

    @Mock
    private LoggingService loggingService;

    private DeviceUpdateDeclarationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceUpdateDeclarationServiceImpl(deviceBaselineQueryService, deviceDeclarationRepository,
                deviceDeclarationService, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private void organizationFollows(int updateDeadlineDays, String minimumMacosVersion) {
        when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(
                new DeviceBaselineEntry(true, true, 300, 12, updateDeadlineDays, minimumMacosVersion, false));
    }

    private void storedEnforcement(Map<String, Object> payload) {
        DeviceDeclaration stored = DeviceDeclaration.builder().organizationId(organizationId)
                .identifier(ENFORCEMENT_IDENTIFIER).type(ENFORCEMENT_TYPE).payload(payload).serverToken("t").build();
        when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, ENFORCEMENT_IDENTIFIER))
                .thenReturn(Optional.of(stored));
    }

    private void noStoredEnforcement() {
        when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, ENFORCEMENT_IDENTIFIER))
                .thenReturn(Optional.empty());
    }

    private void declarationsChange(boolean enforcement, boolean subscriptions, boolean activation) {
        when(deviceDeclarationService.saveDeclaration(eq(organizationId), eq(ENFORCEMENT_IDENTIFIER),
                eq(ENFORCEMENT_TYPE), anyMap())).thenReturn(enforcement);
        when(deviceDeclarationService.saveDeclaration(eq(organizationId), eq(SUBSCRIPTIONS_IDENTIFIER),
                eq(SUBSCRIPTIONS_TYPE), anyMap())).thenReturn(subscriptions);
        when(deviceDeclarationService.saveDeclaration(eq(organizationId), eq(ACTIVATION_IDENTIFIER),
                eq(ACTIVATION_TYPE), anyMap())).thenReturn(activation);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> savedPayload(String identifier, String type) {
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(deviceDeclarationService).saveDeclaration(eq(organizationId), eq(identifier), eq(type),
                payload.capture());
        return payload.getValue();
    }

    @Nested
    @DisplayName("Saving the macOS update declarations")
    class SaveUpdateDeclarations {

        @Test
        @DisplayName("A first enforcement targets the minimum version by the deadline days from today, at 18:00")
        void firstEnforcement_targetsMinimumVersionByDeadline() {
            // Arrange: the organization requires macOS 15.2 within 14 days and has no enforcement yet.
            organizationFollows(14, "15.2");
            noStoredEnforcement();
            declarationsChange(true, true, true);

            // Act: the update declarations are saved.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: the Macs install 15.2 by the end of the working day 14 UTC days from today.
            assertThat(changed).isTrue();
            assertThat(savedPayload(ENFORCEMENT_IDENTIFIER, ENFORCEMENT_TYPE)).containsOnly(
                    Map.entry("TargetOSVersion", "15.2"), Map.entry("TargetLocalDateTime", "2027-01-05T18:00:00"));
        }

        @Test
        @DisplayName("An enforcement of the same target version keeps its stored deadline")
        void sameTargetVersion_keepsDeadline() {
            // Arrange: the stored enforcement already targets 15.2 with an earlier deadline.
            organizationFollows(14, "15.2");
            storedEnforcement(Map.of("TargetOSVersion", "15.2", "TargetLocalDateTime", "2026-12-30T18:00:00"));
            declarationsChange(false, false, false);

            // Act: the update declarations are saved again.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: the deadline does not move and nothing changed.
            assertThat(changed).isFalse();
            assertThat(savedPayload(ENFORCEMENT_IDENTIFIER, ENFORCEMENT_TYPE))
                    .containsEntry("TargetLocalDateTime", "2026-12-30T18:00:00");
        }

        @Test
        @DisplayName("A new target version gets a new deadline counted from today")
        void newTargetVersion_getsNewDeadline() {
            // Arrange: the stored enforcement targets 15.1; the baseline now requires 15.2 within 7 days.
            organizationFollows(7, "15.2");
            storedEnforcement(Map.of("TargetOSVersion", "15.1", "TargetLocalDateTime", "2026-12-01T18:00:00"));
            declarationsChange(true, false, false);

            // Act: the update declarations are saved.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: the new target is due 7 days from today.
            assertThat(changed).isTrue();
            assertThat(savedPayload(ENFORCEMENT_IDENTIFIER, ENFORCEMENT_TYPE)).containsOnly(
                    Map.entry("TargetOSVersion", "15.2"), Map.entry("TargetLocalDateTime", "2026-12-29T18:00:00"));
        }

        @Test
        @DisplayName("A stored deadline that is not text is replaced by a new one")
        void storedDeadlineOfAnotherShape_isReplaced() {
            // Arrange: the stored enforcement of the same version holds a number as its deadline.
            organizationFollows(14, "15.2");
            storedEnforcement(Map.of("TargetOSVersion", "15.2", "TargetLocalDateTime", 20261230));
            declarationsChange(true, false, false);

            // Act: the update declarations are saved.
            service.saveUpdateDeclarations(organizationId);

            // Assert: the deadline is counted from today.
            assertThat(savedPayload(ENFORCEMENT_IDENTIFIER, ENFORCEMENT_TYPE))
                    .containsEntry("TargetLocalDateTime", "2027-01-05T18:00:00");
        }

        @Test
        @DisplayName("The subscriptions ask for the update state and version, and the activation applies both")
        void subscriptionsAndActivation_areSaved() {
            // Arrange: the organization follows its baseline and only the activation changed.
            organizationFollows(14, "14.0");
            noStoredEnforcement();
            declarationsChange(false, false, true);

            // Act: the update declarations are saved.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: one changed declaration is a change; the payloads name Apple's status items and both
            // configurations.
            assertThat(changed).isTrue();
            assertThat(savedPayload(SUBSCRIPTIONS_IDENTIFIER, SUBSCRIPTIONS_TYPE)).isEqualTo(Map.of("StatusItems",
                    List.of(Map.of("Name", "softwareupdate.install-state"),
                            Map.of("Name", "softwareupdate.pending-version"),
                            Map.of("Name", "device.operating-system.version"),
                            Map.of("Name", "device.operating-system.build-version"))));
            assertThat(savedPayload(ACTIVATION_IDENTIFIER, ACTIVATION_TYPE)).isEqualTo(Map.of(
                    "StandardConfigurations", List.of(ENFORCEMENT_IDENTIFIER, SUBSCRIPTIONS_IDENTIFIER)));
        }

        @Test
        @DisplayName("A refused enforcement reaches the caller and nothing after it is saved")
        void refusedEnforcement_stopsTheSave() {
            // Arrange: storing the enforcement is refused.
            organizationFollows(14, "14.0");
            noStoredEnforcement();
            when(deviceDeclarationService.saveDeclaration(eq(organizationId), eq(ENFORCEMENT_IDENTIFIER),
                    eq(ENFORCEMENT_TYPE), anyMap()))
                    .thenThrow(new ValidationException(ExceptionDomainDeviceError.VAL_DECLARATION_CLASS_UNKNOWN));

            // Act and Assert: the refusal reaches the caller.
            assertThatThrownBy(() -> service.saveUpdateDeclarations(organizationId))
                    .isInstanceOf(ValidationException.class);
            // Assert: neither the subscriptions nor the activation is saved.
            verify(deviceDeclarationService, never()).saveDeclaration(eq(organizationId), eq(ACTIVATION_IDENTIFIER),
                    anyString(), anyMap());
            verify(deviceDeclarationService, never()).saveDeclaration(eq(organizationId),
                    eq(SUBSCRIPTIONS_IDENTIFIER), anyString(), anyMap());
        }
    }
}
