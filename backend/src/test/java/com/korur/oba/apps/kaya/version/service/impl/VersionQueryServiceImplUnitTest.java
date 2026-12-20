package com.korur.oba.apps.kaya.version.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.render.service.RenderQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.mapper.VersionMapper;
import com.korur.oba.apps.kaya.version.repository.VersionRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VersionQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final UUID PACK = UUID.randomUUID();

    @Mock
    private VersionRepository versionRepository;
    @Mock
    private RenderQueryService renderQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private KayaUserQueryService kayaUserQueryService;
    @Mock
    private LoggingService loggingService;

    private VersionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new VersionQueryServiceImpl(versionRepository, renderQueryService, packQueryService, kayaUserQueryService,
                new VersionMapper(), loggingService, new SortResolver(new LoggingService()));
    }

    /** A version of the pack with the given number and base, proposed by the given person. */
    private static Version aVersion(int number, Version base, UUID proposer) {
        return Version.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION).packId(PACK).number(number)
                .baseVersion(base).proposedBy(proposer).status(VersionStatus.APPROVED).source(VersionSource.MANUAL)
                .reason("Tighten the guardrails").build();
    }

    @Nested
    @DisplayName("Describing a list of versions with who proposed them and what they build on")
    class GetVersionResponses {

        @Test
        @DisplayName("Every version shows its proposer's name, read in one lookup for the whole list")
        void versionsOfOneProposer_showTheNameFromOneLookup() {
            // Arrange
            // Ada proposed both versions.
            UUID ada = UUID.randomUUID();
            Version first = aVersion(1, null, ada);
            Version second = aVersion(2, first, ada);
            when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of(ada, "Ada Lovelace"));
            when(versionRepository.findByOrganizationIdAndIdIn(eq(ORGANIZATION), anyCollection())).thenReturn(List.of(first));

            // Act: the version list is described.
            List<VersionResponse> versionList = service.getVersionResponses(ORGANIZATION, List.of(second, first));

            // Assert: both show Ada's name, which was read once.
            assertEquals("Ada Lovelace", versionList.get(0).proposedByName());
            assertEquals("Ada Lovelace", versionList.get(1).proposedByName());
            verify(kayaUserQueryService, times(1)).getDisplayNames(eq(ORGANIZATION), anyCollection());
        }

        @Test
        @DisplayName("A version that builds on another shows that base's number, read in one query for the whole list")
        void versionsWithBases_showTheBaseNumbersFromOneQuery() {
            // Arrange
            // Version 3 builds on 2, which builds on 1.
            Version first = aVersion(1, null, UUID.randomUUID());
            Version second = aVersion(2, first, UUID.randomUUID());
            Version third = aVersion(3, second, UUID.randomUUID());
            when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of());
            when(versionRepository.findByOrganizationIdAndIdIn(eq(ORGANIZATION), anyCollection()))
                    .thenReturn(List.of(first, second));

            // Act: the version list is described.
            List<VersionResponse> versionList = service.getVersionResponses(ORGANIZATION, List.of(third, second));

            // Assert: each shows the number of its base, read once.
            assertEquals(2, versionList.get(0).baseVersionNumber());
            assertEquals(1, versionList.get(1).baseVersionNumber());
            verify(versionRepository, times(1)).findByOrganizationIdAndIdIn(eq(ORGANIZATION), anyCollection());
        }

        @Test
        @DisplayName("A first version has no base number, and a list of first versions reads no bases")
        void firstVersionsOnly_haveNoBaseNumberAndReadNoBases() {
            // Arrange
            // The only version is the first of its pack.
            Version first = aVersion(1, null, UUID.randomUUID());
            when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of());

            // Act: the version list is described.
            List<VersionResponse> versionList = service.getVersionResponses(ORGANIZATION, List.of(first));

            // Assert: no base number, and no base was read.
            assertNull(versionList.getFirst().baseVersionNumber());
            verify(versionRepository, never()).findByOrganizationIdAndIdIn(any(), anyCollection());
        }
    }

    @Nested
    @DisplayName("Describing one version")
    class GetVersionResponse {

        @Test
        @DisplayName("One version shows the same proposer name and base number a list shows for it")
        void oneVersion_showsTheSameFieldsAsInAList() {
            // Arrange
            // Grace proposed version 5, which builds on version 4.
            UUID grace = UUID.randomUUID();
            Version base = aVersion(4, null, grace);
            Version draft = aVersion(5, base, grace);
            when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of(grace, "Grace Hopper"));
            when(versionRepository.findByOrganizationIdAndIdIn(eq(ORGANIZATION), anyCollection())).thenReturn(List.of(base));

            // Act: the version is described.
            VersionResponse version = service.getVersionResponse(ORGANIZATION, draft);

            // Assert: Grace's name and base number 4.
            assertEquals("Grace Hopper", version.proposedByName());
            assertEquals(4, version.baseVersionNumber());
        }
    }

    @Nested
    @DisplayName("Describing the versions that another list points at")
    class GetVersionResponsesByIds {

        @Test
        @DisplayName("Each version read is found under its id, with its proposer's name")
        void readVersions_areFoundUnderTheirIdsWithTheProposersName() {
            // Arrange
            // Ada proposed the version a release points at.
            UUID ada = UUID.randomUUID();
            Version cause = aVersion(1, null, ada);
            when(versionRepository.findByOrganizationIdAndIdIn(ORGANIZATION, Set.of(cause.getId()))).thenReturn(List.of(cause));
            when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of(ada, "Ada Lovelace"));

            // Act: the release list asks for its cause versions.
            Map<UUID, VersionResponse> causeVersions = service.getVersionResponsesByIds(ORGANIZATION, Set.of(cause.getId()));

            // Assert: the version is found under its id, with Ada's name.
            assertEquals("Ada Lovelace", causeVersions.get(cause.getId()).proposedByName());
        }

        @Test
        @DisplayName("A version the organization does not hold is left out")
        void unknownVersion_isLeftOut() {
            // Arrange
            // The organization holds no version with the id asked for.
            UUID unknown = UUID.randomUUID();
            when(versionRepository.findByOrganizationIdAndIdIn(ORGANIZATION, Set.of(unknown))).thenReturn(List.of());
            when(kayaUserQueryService.getDisplayNames(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of());

            // Act: a list asks for the version.
            Map<UUID, VersionResponse> versions = service.getVersionResponsesByIds(ORGANIZATION, Set.of(unknown));

            // Assert: nothing is found.
            assertTrue(versions.isEmpty());
        }
    }
}
