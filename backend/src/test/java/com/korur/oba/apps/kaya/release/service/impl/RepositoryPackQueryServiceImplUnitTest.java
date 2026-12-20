package com.korur.oba.apps.kaya.release.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.pack.dto.response.PackResponse;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.mapper.PackMapper;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.mapper.ReleaseMapper;
import com.korur.oba.apps.kaya.release.repository.ReleaseRepository;
import com.korur.oba.apps.kaya.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepositoryPackQueryServiceImplUnitTest {

    @Mock
    private RepositoryPackRepository repositoryPackRepository;
    @Mock
    private ReleaseRepository releaseRepository;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private ReleaseMapper releaseMapper;
    @Mock
    private PackMapper packMapper;
    @Mock
    private LoggingService loggingService;

    private RepositoryPackQueryServiceImpl service;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        service = new RepositoryPackQueryServiceImpl(repositoryPackRepository, releaseRepository, packQueryService,
                versionQueryService, releaseQueryService, repositoryQueryService, releaseMapper, packMapper, loggingService);
        organizationId = UUID.randomUUID();
    }

    @Test
    void getRepositoryIdsOfPack_listedPack_returnsListingRepositories() {
        Pack pack = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("listed").build();
        List<UUID> listing = List.of(UUID.randomUUID());
        when(packQueryService.getEntityById(organizationId, pack.getId())).thenReturn(pack);
        when(repositoryPackRepository.findRepositoryIdsByPackId(pack.getId())).thenReturn(listing);

        List<UUID> result = service.getRepositoryIdsOfPack(organizationId, pack.getId());

        assertEquals(listing, result);
        verify(releaseQueryService, never()).getActiveRepositoryIds(organizationId);
    }

    @Test
    void getRepositoryIdsOfPack_requiredPack_returnsEveryActiveRepository() {
        Pack pack = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("required")
                .required(true).build();
        List<UUID> active = List.of(UUID.randomUUID(), UUID.randomUUID());
        when(packQueryService.getEntityById(organizationId, pack.getId())).thenReturn(pack);
        when(releaseQueryService.getActiveRepositoryIds(organizationId)).thenReturn(active);

        List<UUID> result = service.getRepositoryIdsOfPack(organizationId, pack.getId());

        assertEquals(active, result);
        verify(repositoryPackRepository, never()).findRepositoryIdsByPackId(pack.getId());
    }

    @Nested
    @DisplayName("Listing the packs with where they are mounted and when they last changed")
    class GetPacksWithMountPaths {

        @Test
        @DisplayName("A pack with a current version shows when that version was decided and who proposed it")
        void packWithACurrentVersion_showsItsLastChange() {
            // Arrange
            // Ada proposed the current version of the backend pack, decided on 18 December.
            UUID proposer = UUID.randomUUID();
            Instant decidedAt = Instant.parse("2026-12-18T14:02:00Z");
            VersionResponse current = new VersionResponse(UUID.randomUUID(), UUID.randomUUID(), 3, VersionStatus.APPROVED,
                    null, proposer, VersionSource.MANUAL, "Tighten the guardrails", false, null, null, decidedAt, null, null,
                    "Ada Lovelace", null, null, null);
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of());
            when(packQueryService.getPacks(organizationId)).thenReturn(List.of(aPack("backend", current.id())));
            when(versionQueryService.getVersionResponsesByIds(organizationId, Set.of(current.id())))
                    .thenReturn(Map.of(current.id(), current));

            // Act: a member opens the pack list.
            List<PackResponse> packList = service.getPacksWithMountPaths(organizationId);

            // Assert: the pack shows the decision time and Ada, by id and by name.
            assertEquals(decidedAt, packList.getFirst().lastChangedAt());
            assertEquals(proposer, packList.getFirst().lastChangedBy());
            assertEquals("Ada Lovelace", packList.getFirst().lastChangedByName());
        }

        @Test
        @DisplayName("A pack without a current version shows no last change")
        void packWithoutACurrentVersion_showsNoLastChange() {
            // Arrange
            // The frontend pack has no approved version yet.
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of());
            when(packQueryService.getPacks(organizationId)).thenReturn(List.of(aPack("frontend", null)));

            // Act: a member opens the pack list.
            List<PackResponse> packList = service.getPacksWithMountPaths(organizationId);

            // Assert: the pack shows no last change.
            assertNull(packList.getFirst().lastChangedAt());
            assertNull(packList.getFirst().lastChangedBy());
        }

        private PackResponse aPack(String name, UUID currentVersionId) {
            return new PackResponse(UUID.randomUUID(), name, null, null, currentVersionId, false, List.of(), null, null,
                    null, null, null, null);
        }
    }
}
