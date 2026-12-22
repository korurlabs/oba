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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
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
 * Pins how the macOS update declarations are stored: the target version from Apple's latest security release
 * of the baseline minimum's major version, the deadline counted from the day the target was first saved, the
 * subscriptions and the activation. A payload equal to the stored one keeps its server token in
 * DeviceDeclarationService, so an equal or changed payload here stands for a kept or new token.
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
    private static final LocalDate TODAY = LocalDate.parse("2026-12-22");

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    @Mock
    private AppleSecurityReleaseQueryService appleSecurityReleaseQueryService;

    @Mock
    private DeviceDeclarationRepository deviceDeclarationRepository;

    @Mock
    private DeviceDeclarationService deviceDeclarationService;

    @Mock
    private LoggingService loggingService;

    private DeviceUpdateDeclarationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceUpdateDeclarationServiceImpl(deviceBaselineQueryService,
                appleSecurityReleaseQueryService, deviceDeclarationRepository,
                deviceDeclarationService, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private void organizationFollows(int updateDeadlineDays, String minimumMacosVersion) {
        when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(
                new DeviceBaselineEntry(true, true, 300, 12, updateDeadlineDays, minimumMacosVersion, false));
    }

    private void appleReleased(int majorVersion, String... productVersions) {
        List<AppleSecurityReleaseEntry> releases = new ArrayList<>();
        for (String productVersion : productVersions) {
            releases.add(new AppleSecurityReleaseEntry(productVersion, majorVersion, TODAY, null));
        }
        when(appleSecurityReleaseQueryService.listReleasesOfMajorVersions(Set.of(majorVersion))).thenReturn(releases);
    }

    private void storedEnforcement(Map<String, Object> payload, LocalDate deadlineStartDay) {
        DeviceDeclaration stored = DeviceDeclaration.builder().organizationId(organizationId)
                .identifier(ENFORCEMENT_IDENTIFIER).type(ENFORCEMENT_TYPE).payload(payload).serverToken("t")
                .deadlineStartDay(deadlineStartDay).build();
        when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, ENFORCEMENT_IDENTIFIER))
                .thenReturn(Optional.of(stored));
    }

    private void noStoredEnforcement() {
        when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, ENFORCEMENT_IDENTIFIER))
                .thenReturn(Optional.empty());
    }

    private void declarationsChange(boolean enforcement, boolean subscriptions, boolean activation) {
        when(deviceDeclarationService.saveDeclaration(eq(organizationId), eq(ENFORCEMENT_IDENTIFIER),
                eq(ENFORCEMENT_TYPE), anyMap(), any(LocalDate.class))).thenReturn(enforcement);
        otherDeclarationsChange(subscriptions, activation);
    }

    private void otherDeclarationsChange(boolean subscriptions, boolean activation) {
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> savedEnforcement(LocalDate expectedDeadlineStartDay) {
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(deviceDeclarationService).saveDeclaration(eq(organizationId), eq(ENFORCEMENT_IDENTIFIER),
                eq(ENFORCEMENT_TYPE), payload.capture(), eq(expectedDeadlineStartDay));
        return payload.getValue();
    }

    @Nested
    @DisplayName("Saving the macOS update declarations")
    class SaveUpdateDeclarations {

        @Test
        @DisplayName("A first enforcement targets the latest release of the minimum's major version, due at 18:00")
        void firstEnforcement_targetsLatestReleaseOfMajorVersion() {
            // Arrange: the baseline requires 15.0 within 14 days; Apple released three 15.x versions.
            organizationFollows(14, "15.0");
            appleReleased(15, "15.9", "15.10", "15.2");
            noStoredEnforcement();
            declarationsChange(true, true, true);

            // Act: the update declarations are saved.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: the Macs install 15.10, not the minimum, by the end of the working day 14 UTC days from
            // today, and today is kept as the day the deadline counts from.
            assertThat(changed).isTrue();
            assertThat(savedEnforcement(TODAY)).containsOnly(
                    Map.entry("TargetOSVersion", "15.10"), Map.entry("TargetLocalDateTime", "2027-01-05T18:00:00"));
        }

        @Test
        @DisplayName("An unchanged baseline and release give the stored payload again, so the token stays")
        void unchangedBaseline_keepsPayload() {
            // Arrange: the stored enforcement targets 15.2, counted from two days ago with 14 days.
            Map<String, Object> stored = Map.of("TargetOSVersion", "15.2", "TargetLocalDateTime",
                    "2027-01-03T18:00:00");
            organizationFollows(14, "15.0");
            appleReleased(15, "15.2");
            storedEnforcement(stored, TODAY.minusDays(2));
            declarationsChange(false, false, false);

            // Act: the update declarations are saved again.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: the payload equals the stored one and the start day stays.
            assertThat(changed).isFalse();
            assertThat(savedEnforcement(TODAY.minusDays(2))).isEqualTo(stored);
        }

        @Test
        @DisplayName("A change of only the deadline days moves the deadline from the same start day")
        void changedDeadlineDays_movesDeadline() {
            // Arrange: the stored enforcement of 15.2 counted 14 days from two days ago; the baseline now says 7.
            organizationFollows(7, "15.0");
            appleReleased(15, "15.2");
            storedEnforcement(Map.of("TargetOSVersion", "15.2", "TargetLocalDateTime", "2027-01-03T18:00:00"),
                    TODAY.minusDays(2));
            declarationsChange(true, false, false);

            // Act: the update declarations are saved.
            service.saveUpdateDeclarations(organizationId);

            // Assert: the deadline is 7 days from the same start day, a changed payload and so a new token.
            assertThat(savedEnforcement(TODAY.minusDays(2))).containsOnly(
                    Map.entry("TargetOSVersion", "15.2"), Map.entry("TargetLocalDateTime", "2026-12-27T18:00:00"));
        }

        @Test
        @DisplayName("A newer release becomes the target with a deadline counted from today")
        void newerRelease_startsNewDeadline() {
            // Arrange: the stored enforcement targets 15.1; Apple has since released 15.2.
            organizationFollows(7, "15.0");
            appleReleased(15, "15.1", "15.2");
            storedEnforcement(Map.of("TargetOSVersion", "15.1", "TargetLocalDateTime", "2026-12-08T18:00:00"),
                    TODAY.minusDays(21));
            declarationsChange(true, false, false);

            // Act: the update declarations are saved.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: the new target is due 7 days from today, a changed payload and so a new token.
            assertThat(changed).isTrue();
            assertThat(savedEnforcement(TODAY)).containsOnly(
                    Map.entry("TargetOSVersion", "15.2"), Map.entry("TargetLocalDateTime", "2026-12-29T18:00:00"));
        }

        @Test
        @DisplayName("Without a release of the major version no enforcement is saved and the activation omits it")
        void noRelease_savesNoEnforcement() {
            // Arrange: the baseline requires 27.0 and Apple has released no 27.x yet.
            organizationFollows(14, "27.0");
            appleReleased(27);
            noStoredEnforcement();
            otherDeclarationsChange(true, true);

            // Act: the update declarations are saved.
            boolean changed = service.saveUpdateDeclarations(organizationId);

            // Assert: no enforcement is stored and the activation names only the subscriptions.
            assertThat(changed).isTrue();
            verify(deviceDeclarationService, never()).saveDeclaration(eq(organizationId),
                    eq(ENFORCEMENT_IDENTIFIER), anyString(), anyMap(), any());
            assertThat(savedPayload(ACTIVATION_IDENTIFIER, ACTIVATION_TYPE)).isEqualTo(Map.of(
                    "StandardConfigurations", List.of(SUBSCRIPTIONS_IDENTIFIER)));
        }

        @Test
        @DisplayName("The subscriptions ask for the update state and version, and the activation applies both")
        void subscriptionsAndActivation_areSaved() {
            // Arrange: the organization follows its baseline and only the activation changed.
            organizationFollows(14, "14.0");
            appleReleased(14, "14.8");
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
            appleReleased(14, "14.8");
            noStoredEnforcement();
            when(deviceDeclarationService.saveDeclaration(eq(organizationId), eq(ENFORCEMENT_IDENTIFIER),
                    eq(ENFORCEMENT_TYPE), anyMap(), any(LocalDate.class)))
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
