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
import com.korur.oba.apps.kaya.release.entity.RepositoryPack;
import com.korur.oba.apps.kaya.release.mapper.ReleaseMapper;
import com.korur.oba.apps.kaya.release.repository.ReleaseRepository;
import com.korur.oba.apps.kaya.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
        @DisplayName("The folders of every pack are read once across the repositories, each once and sorted")
        void packMountedInSeveralFolders_handsItsFoldersSortedAndOnce() {
            // Arrange
            // The backend pack is mounted in projects/b in one repository and in projects/a in both.
            Pack backend = aPack("backend", null);
            RepositoryResponse first = aRepository();
            RepositoryResponse second = aRepository();
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of(first, second));
            when(packQueryService.getLiveEntities(organizationId)).thenReturn(List.of(backend));
            when(repositoryPackRepository.findByRepositoryIdInAndRootPathIsNotNullOrderByRootPathAsc(
                    List.of(first.id(), second.id())))
                    .thenReturn(List.of(aMount(first, backend, "projects/b"), aMount(first, backend, "projects/a"),
                            aMount(second, backend, "projects/a")));

            // Act: a member opens the pack list.
            service.getPacksWithMountPaths(organizationId);

            // Assert: the mapper got each folder of the pack once, sorted.
            verify(packMapper).toListResponses(List.of(backend), Map.of(backend.getId(), List.of("projects/a", "projects/b")),
                    Map.of());
        }

        @Test
        @DisplayName("The current versions of the packs are read in one query and handed to the mapper")
        void packsWithAndWithoutACurrentVersion_readTheCurrentVersionsOnce() {
            // Arrange
            // The backend pack has an approved version proposed by Ada; the frontend pack has none yet.
            VersionResponse current = VersionResponse.builder().id(UUID.randomUUID()).proposedBy(UUID.randomUUID())
                    .decidedAt(Instant.parse("2026-12-18T14:02:00Z")).proposedByName("Ada Lovelace").build();
            Pack backend = aPack("backend", current.id());
            Pack frontend = aPack("frontend", null);
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of());
            when(packQueryService.getLiveEntities(organizationId)).thenReturn(List.of(backend, frontend));
            when(versionQueryService.getVersionResponsesByIds(organizationId, Set.of(current.id())))
                    .thenReturn(Map.of(current.id(), current));

            // Act: a member opens the pack list.
            service.getPacksWithMountPaths(organizationId);

            // Assert: only the backend's current version was read, and the mapper got it for the list.
            verify(versionQueryService, times(1)).getVersionResponsesByIds(organizationId, Set.of(current.id()));
            verify(packMapper).toListResponses(List.of(backend, frontend), Map.of(), Map.of(current.id(), current));
        }

        @Test
        @DisplayName("An organization without repositories reads no mount rows")
        void noRepositories_readsNoMountRows() {
            // Arrange
            // The organization has a pack but no repository yet.
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of());
            when(packQueryService.getLiveEntities(organizationId)).thenReturn(List.of(aPack("backend", null)));

            // Act: a member opens the pack list.
            service.getPacksWithMountPaths(organizationId);

            // Assert: no mount row was read.
            verify(repositoryPackRepository, never()).findByRepositoryIdInAndRootPathIsNotNullOrderByRootPathAsc(anyList());
        }

        @Test
        @DisplayName("The list is the one the mapper builds")
        void anyList_isTheMappersList() {
            // Arrange
            // The mapper describes the organization's only pack.
            Pack backend = aPack("backend", null);
            PackResponse described = PackResponse.builder().id(backend.getId()).name("backend").mountPaths(List.of()).build();
            when(repositoryQueryService.getRepositories(organizationId)).thenReturn(List.of());
            when(packQueryService.getLiveEntities(organizationId)).thenReturn(List.of(backend));
            when(packMapper.toListResponses(List.of(backend), Map.of(), Map.of())).thenReturn(List.of(described));

            // Act: a member opens the pack list.
            List<PackResponse> packList = service.getPacksWithMountPaths(organizationId);

            // Assert: the list is the mapper's.
            assertEquals(List.of(described), packList);
        }

        private Pack aPack(String name, UUID currentVersionId) {
            return Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name(name)
                    .currentVersionId(currentVersionId).build();
        }

        private RepositoryResponse aRepository() {
            return new RepositoryResponse(UUID.randomUUID(), "r", "github.com/o/r", null, RepositoryStatus.ACTIVE, null, null);
        }

        private RepositoryPack aMount(RepositoryResponse repository, Pack pack, String rootPath) {
            return RepositoryPack.builder().repositoryId(repository.id()).packId(pack.getId()).position(0).rootPath(rootPath)
                    .build();
        }
    }
}
