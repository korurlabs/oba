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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.render.service.RenderQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.mapper.VersionMapper;
import com.korur.oba.apps.kaya.version.repository.VersionRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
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
    private VersionMapper versionMapper;
    @Mock
    private LoggingService loggingService;

    private VersionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new VersionQueryServiceImpl(versionRepository, renderQueryService, packQueryService, versionMapper,
                loggingService, new SortResolver(new LoggingService()));
        // The mapper describes each version by its id and number, in the order given.
        when(versionMapper.toResponses(eq(ORGANIZATION), anyList(), anyMap()))
                .thenAnswer(invocation -> responsesOf(invocation.getArgument(1)));
    }

    /** A version of the pack with the given number and base, proposed by the given person. */
    private static Version aVersion(int number, Version base, UUID proposer) {
        return Version.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION).packId(PACK).number(number)
                .baseVersion(base).proposedBy(proposer).status(VersionStatus.APPROVED).source(VersionSource.MANUAL)
                .reason("Tighten the guardrails").build();
    }

    /** The responses the mocked mapper gives: one per version, with its id and number. */
    private static List<VersionResponse> responsesOf(List<Version> versions) {
        List<VersionResponse> responses = new ArrayList<>();
        for (Version version : versions) {
            responses.add(VersionResponse.builder().id(version.getId()).number(version.getNumber()).build());
        }
        return responses;
    }

    @Nested
    @DisplayName("Describing a list of versions with who proposed them and what they build on")
    class GetVersionResponses {

        @Test
        @DisplayName("The numbers of the bases are read in one query for the whole list and handed to the mapper")
        void versionsWithBases_readTheBaseNumbersInOneQuery() {
            // Arrange
            // Version 3 builds on 2, which builds on 1.
            Version first = aVersion(1, null, UUID.randomUUID());
            Version second = aVersion(2, first, UUID.randomUUID());
            Version third = aVersion(3, second, UUID.randomUUID());
            when(versionRepository.findByOrganizationIdAndIdIn(eq(ORGANIZATION), anyCollection()))
                    .thenReturn(List.of(first, second));

            // Act: the version list is described.
            service.getVersionResponses(ORGANIZATION, List.of(third, second));

            // Assert: the bases were read once, and the mapper got the list with each base's number.
            verify(versionRepository, times(1)).findByOrganizationIdAndIdIn(ORGANIZATION, Set.of(second.getId(), first.getId()));
            verify(versionMapper).toResponses(ORGANIZATION, List.of(third, second),
                    Map.of(first.getId(), 1, second.getId(), 2));
        }

        @Test
        @DisplayName("A list of first versions reads no bases")
        void firstVersionsOnly_readNoBases() {
            // Arrange
            // The only version is the first of its pack.
            Version first = aVersion(1, null, UUID.randomUUID());

            // Act: the version list is described.
            service.getVersionResponses(ORGANIZATION, List.of(first));

            // Assert: no base was read, and the mapper got no base numbers.
            verify(versionRepository, never()).findByOrganizationIdAndIdIn(any(), anyCollection());
            verify(versionMapper).toResponses(ORGANIZATION, List.of(first), Map.of());
        }
    }

    @Nested
    @DisplayName("Describing one version")
    class GetVersionResponse {

        @Test
        @DisplayName("One version is described as a list of one, with its base number")
        void oneVersion_isDescribedAsAListOfOne() {
            // Arrange
            // Version 5 builds on version 4.
            Version base = aVersion(4, null, UUID.randomUUID());
            Version draft = aVersion(5, base, UUID.randomUUID());
            when(versionRepository.findByOrganizationIdAndIdIn(eq(ORGANIZATION), anyCollection())).thenReturn(List.of(base));

            // Act: the version is described.
            VersionResponse version = service.getVersionResponse(ORGANIZATION, draft);

            // Assert: the mapper described the version with base number 4.
            assertEquals(draft.getId(), version.id());
            verify(versionMapper).toResponses(ORGANIZATION, List.of(draft), Map.of(base.getId(), 4));
        }
    }

    @Nested
    @DisplayName("Describing the versions that another list points at")
    class GetVersionResponsesByIds {

        @Test
        @DisplayName("Each version read is found under its id")
        void readVersions_areFoundUnderTheirIds() {
            // Arrange
            // A release points at a version the organization holds.
            Version cause = aVersion(1, null, UUID.randomUUID());
            when(versionRepository.findByOrganizationIdAndIdIn(ORGANIZATION, Set.of(cause.getId()))).thenReturn(List.of(cause));

            // Act: the release list asks for its cause versions.
            Map<UUID, VersionResponse> causeVersions = service.getVersionResponsesByIds(ORGANIZATION, Set.of(cause.getId()));

            // Assert: the version is found under its id.
            assertEquals(1, causeVersions.size());
            assertEquals(1, causeVersions.get(cause.getId()).number());
        }

        @Test
        @DisplayName("A version the organization does not hold is left out")
        void unknownVersion_isLeftOut() {
            // Arrange
            // The organization holds no version with the id asked for.
            UUID unknown = UUID.randomUUID();
            when(versionRepository.findByOrganizationIdAndIdIn(ORGANIZATION, Set.of(unknown))).thenReturn(List.of());

            // Act: a list asks for the version.
            Map<UUID, VersionResponse> versions = service.getVersionResponsesByIds(ORGANIZATION, Set.of(unknown));

            // Assert: nothing is found.
            assertTrue(versions.isEmpty());
        }
    }
}
