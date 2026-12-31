package com.korur.oba.apps.skills.settings.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.settings.dto.embedded.SettingsIndex;
import com.korur.oba.apps.skills.settings.entity.Settings;
import com.korur.oba.apps.skills.settings.repository.SettingsRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SettingsServicesUnitTest {

    @Mock
    private SettingsRepository settingsRepository;
    @Mock
    private LoggingService loggingService;

    private SettingsQueryServiceImpl settingsQueryService;
    private SettingsServiceImpl settingsService;
    private UUID organizationId;
    private UUID versionId;

    @BeforeEach
    void setUp() {
        settingsQueryService = new SettingsQueryServiceImpl(settingsRepository, loggingService);
        settingsService = new SettingsServiceImpl(settingsRepository, loggingService);
        organizationId = UUID.randomUUID();
        versionId = UUID.randomUUID();
    }

    @Test
    void getEntityByVersionId_versionWithSettings_returnsThemFromTheOrganization() {
        Settings settings = Settings.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .versionId(versionId)
                .contentBlobId(UUID.randomUUID())
                .build();
        when(settingsRepository.findByOrganizationIdAndVersionId(organizationId, versionId))
                .thenReturn(Optional.of(settings));

        Optional<Settings> result = settingsQueryService.getEntityByVersionId(organizationId, versionId);

        assertTrue(result.isPresent());
        assertEquals(settings, result.get());
    }

    @Test
    void getEntityByVersionId_versionWithoutSettings_returnsEmpty() {
        when(settingsRepository.findByOrganizationIdAndVersionId(organizationId, versionId)).thenReturn(Optional.empty());

        Optional<Settings> result = settingsQueryService.getEntityByVersionId(organizationId, versionId);

        assertTrue(result.isEmpty());
    }

    @Test
    void replaceVersion_index_deletesFirstAndWritesSettings() {
        UUID blobId = UUID.randomUUID();
        when(settingsRepository.save(any(Settings.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Optional<Settings> result = settingsService.replaceVersion(organizationId, versionId, new SettingsIndex(blobId));

        InOrder order = inOrder(settingsRepository);
        order.verify(settingsRepository).deleteByVersion(organizationId, versionId);
        order.verify(settingsRepository).save(any(Settings.class));
        assertTrue(result.isPresent());
        assertEquals(organizationId, result.get().getOrganizationId());
        assertEquals(versionId, result.get().getVersionId());
        assertEquals(blobId, result.get().getContentBlobId());
    }

    @Test
    void replaceVersion_noSettingsFile_deletesOnly() {
        Optional<Settings> result = settingsService.replaceVersion(organizationId, versionId, null);

        verify(settingsRepository).deleteByVersion(organizationId, versionId);
        verify(settingsRepository, never()).save(any(Settings.class));
        assertTrue(result.isEmpty());
    }
}
