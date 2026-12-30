package com.korur.oba.apps.skills.pack.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.dto.request.PackUpdateRequest;
import com.korur.oba.apps.skills.pack.dto.response.PackDetailResponse;
import com.korur.oba.apps.skills.pack.dto.response.PackRepositoryResponse;
import com.korur.oba.apps.skills.pack.dto.response.PackResponse;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * Purpose:
 * Pins every field of the pack responses, the pack detail and its repository rows, and the fields a
 * pack update writes, so a field left out of a mapping fails here.
 *
 * Bigger picture:
 * The folders and current versions a test passes in are the values the callers read in other
 * domains; the proposers' names come from a mocked {@link SkillsUserQueryService}, so a test chooses
 * them and checks that a list names its people in one lookup.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping a pack")
class PackMapperUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();

    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    private PackMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new PackMapper(skillsUserQueryService);
    }

    // A pack with every field set to a distinct value, deleted so deletedAt is filled too.
    private static Pack aPack() {
        return Pack.builder()
                .id(UUID.randomUUID())
                .organizationId(ORGANIZATION)
                .name("backend")
                .description("Java conventions shared by every backend repository")
                .parentPackId(UUID.randomUUID())
                .currentVersionId(UUID.randomUUID())
                .required(true)
                .createdAt(Instant.parse("2026-10-23T09:15:00Z"))
                .updatedAt(Instant.parse("2026-11-02T10:00:00Z"))
                .deletedAt(Instant.parse("2026-12-05T10:00:00Z"))
                .build();
    }

    // A pack without an approved version.
    private static Pack aPackWithoutVersion(String name) {
        return Pack.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION).name(name).build();
    }

    // The current version of a pack, decided on 18 December and proposed by Ada.
    private static Version aCurrentVersion(UUID versionId) {
        return Version.builder()
                .id(versionId)
                .organizationId(ORGANIZATION)
                .proposedBy(UUID.randomUUID())
                .decidedAt(Instant.parse("2026-12-18T14:02:00Z"))
                .build();
    }

    @Nested
    @DisplayName("Describing one pack with its folders")
    class ToResponse {

        @Test
        @DisplayName("Every field of the pack and its folders reach the response, without a last change")
        void pack_mapsEveryField() {
            // Arrange: a pack mounted in two folders.
            Pack pack = aPack();

            // Act: the pack is described.
            PackResponse packResponse = mapper.toResponse(pack, List.of("projects/kagi", "projects/yurt"));

            // Assert: every field carries its value and the last change stays empty.
            assertThat(packResponse.id()).isEqualTo(pack.getId());
            assertThat(packResponse.name()).isEqualTo("backend");
            assertThat(packResponse.description()).isEqualTo("Java conventions shared by every backend repository");
            assertThat(packResponse.parentPackId()).isEqualTo(pack.getParentPackId());
            assertThat(packResponse.currentVersionId()).isEqualTo(pack.getCurrentVersionId());
            assertThat(packResponse.required()).isTrue();
            assertThat(packResponse.mountPaths()).containsExactly("projects/kagi", "projects/yurt");
            assertThat(packResponse.createdAt()).isEqualTo(Instant.parse("2026-10-23T09:15:00Z"));
            assertThat(packResponse.updatedAt()).isEqualTo(Instant.parse("2026-11-02T10:00:00Z"));
            assertThat(packResponse.deletedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
            assertThat(packResponse.lastChangedAt()).isNull();
            assertThat(packResponse.lastChangedBy()).isNull();
            assertThat(packResponse.lastChangedByName()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing packs on their own")
    class ToResponses {

        @Test
        @DisplayName("Packs keep the given order, each with every field of its own, empty folders and no last change")
        void packs_keepTheirOrderWithoutFoldersOrLastChange() {
            // Arrange
            // Two packs with every field set, each to its own value.
            Pack backend = aPack();
            Pack frontend = Pack.builder()
                    .id(UUID.randomUUID())
                    .organizationId(ORGANIZATION)
                    .name("frontend")
                    .description("React conventions shared by every web app")
                    .parentPackId(UUID.randomUUID())
                    .currentVersionId(UUID.randomUUID())
                    .required(false)
                    .createdAt(Instant.parse("2026-10-24T09:15:00Z"))
                    .updatedAt(Instant.parse("2026-11-03T10:00:00Z"))
                    .deletedAt(Instant.parse("2026-12-06T10:00:00Z"))
                    .build();

            // Act: the packs are described.
            List<PackResponse> packList = mapper.toResponses(List.of(backend, frontend));

            // Assert: the order is kept, every field carries its own pack's value, and neither pack has
            // folders or a last change.
            PackResponse backendResponse = packList.get(0);
            assertThat(backendResponse.id()).isEqualTo(backend.getId());
            assertThat(backendResponse.name()).isEqualTo("backend");
            assertThat(backendResponse.description()).isEqualTo("Java conventions shared by every backend repository");
            assertThat(backendResponse.parentPackId()).isEqualTo(backend.getParentPackId());
            assertThat(backendResponse.currentVersionId()).isEqualTo(backend.getCurrentVersionId());
            assertThat(backendResponse.required()).isTrue();
            assertThat(backendResponse.mountPaths()).isEmpty();
            assertThat(backendResponse.createdAt()).isEqualTo(Instant.parse("2026-10-23T09:15:00Z"));
            assertThat(backendResponse.updatedAt()).isEqualTo(Instant.parse("2026-11-02T10:00:00Z"));
            assertThat(backendResponse.deletedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
            assertThat(backendResponse.lastChangedAt()).isNull();
            assertThat(backendResponse.lastChangedBy()).isNull();
            assertThat(backendResponse.lastChangedByName()).isNull();
            PackResponse frontendResponse = packList.get(1);
            assertThat(frontendResponse.id()).isEqualTo(frontend.getId());
            assertThat(frontendResponse.name()).isEqualTo("frontend");
            assertThat(frontendResponse.description()).isEqualTo("React conventions shared by every web app");
            assertThat(frontendResponse.parentPackId()).isEqualTo(frontend.getParentPackId());
            assertThat(frontendResponse.currentVersionId()).isEqualTo(frontend.getCurrentVersionId());
            assertThat(frontendResponse.required()).isFalse();
            assertThat(frontendResponse.mountPaths()).isEmpty();
            assertThat(frontendResponse.createdAt()).isEqualTo(Instant.parse("2026-10-24T09:15:00Z"));
            assertThat(frontendResponse.updatedAt()).isEqualTo(Instant.parse("2026-11-03T10:00:00Z"));
            assertThat(frontendResponse.deletedAt()).isEqualTo(Instant.parse("2026-12-06T10:00:00Z"));
            assertThat(frontendResponse.lastChangedAt()).isNull();
            assertThat(frontendResponse.lastChangedBy()).isNull();
            assertThat(frontendResponse.lastChangedByName()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing the pack list with folders and last changes")
    class ToListResponses {

        @Test
        @DisplayName("Every field of the pack, its folders and its current version's decision reach the response")
        void packWithFoldersAndAVersion_mapsEveryField() {
            // Arrange
            // A pack mounted in one folder whose current version Ada proposed.
            Pack pack = aPack();
            Version currentVersion = aCurrentVersion(pack.getCurrentVersionId());
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(currentVersion.getProposedBy())))
                    .thenReturn(Map.of(currentVersion.getProposedBy(), "Ada Lovelace"));

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(pack),
                    Map.of(pack.getId(), List.of("projects/kagi")), List.of(currentVersion));

            // Assert: every field carries its value.
            PackResponse packResponse = packList.getFirst();
            assertThat(packResponse.id()).isEqualTo(pack.getId());
            assertThat(packResponse.name()).isEqualTo("backend");
            assertThat(packResponse.description()).isEqualTo("Java conventions shared by every backend repository");
            assertThat(packResponse.parentPackId()).isEqualTo(pack.getParentPackId());
            assertThat(packResponse.currentVersionId()).isEqualTo(pack.getCurrentVersionId());
            assertThat(packResponse.required()).isTrue();
            assertThat(packResponse.mountPaths()).containsExactly("projects/kagi");
            assertThat(packResponse.createdAt()).isEqualTo(Instant.parse("2026-10-23T09:15:00Z"));
            assertThat(packResponse.updatedAt()).isEqualTo(Instant.parse("2026-11-02T10:00:00Z"));
            assertThat(packResponse.deletedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
            assertThat(packResponse.lastChangedAt()).isEqualTo(Instant.parse("2026-12-18T14:02:00Z"));
            assertThat(packResponse.lastChangedBy()).isEqualTo(currentVersion.getProposedBy());
            assertThat(packResponse.lastChangedByName()).isEqualTo("Ada Lovelace");
        }

        @Test
        @DisplayName("A pack without an approved version or folders shows an empty list and no last change")
        void packWithoutVersionOrFolders_showsNothingExtra() {
            // Arrange: a new pack that no repository mounts in a folder.
            Pack pack = aPackWithoutVersion("frontend");

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(pack), Map.of(), List.of());

            // Assert: the folders and the last change are empty, and nobody is looked up.
            PackResponse packResponse = packList.getFirst();
            assertThat(packResponse.mountPaths()).isEmpty();
            assertThat(packResponse.lastChangedAt()).isNull();
            assertThat(packResponse.lastChangedBy()).isNull();
            assertThat(packResponse.lastChangedByName()).isNull();
            verifyNoInteractions(skillsUserQueryService);
        }

        @Test
        @DisplayName("A current version that was not read leaves the last change empty")
        void unreadCurrentVersion_leavesTheLastChangeEmpty() {
            // Arrange: a pack whose current version is missing from what was read.
            Pack pack = aPack();

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(pack), Map.of(), List.of());

            // Assert: the pack is listed without a last change.
            assertThat(packList.getFirst().id()).isEqualTo(pack.getId());
            assertThat(packList.getFirst().lastChangedAt()).isNull();
            assertThat(packList.getFirst().lastChangedByName()).isNull();
        }

        @Test
        @DisplayName("Packs keep the given order, each with its own folders and last change, named in one lookup")
        void severalPacks_keepTheirOrderWithTheirOwnValues() {
            // Arrange
            // Two packs, the first mounted and versioned, the second neither.
            Pack backend = aPack();
            Pack frontend = aPackWithoutVersion("frontend");
            Version currentVersion = aCurrentVersion(backend.getCurrentVersionId());
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(currentVersion.getProposedBy())))
                    .thenReturn(Map.of(currentVersion.getProposedBy(), "Ada Lovelace"));

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(backend, frontend),
                    Map.of(backend.getId(), List.of("projects/kagi")), List.of(currentVersion));

            // Assert: the order is kept, only the backend shows a folder and a last change, and the names
            // were read once.
            assertThat(packList).extracting(PackResponse::id).containsExactly(backend.getId(), frontend.getId());
            assertThat(packList).extracting(PackResponse::mountPaths)
                    .containsExactly(List.of("projects/kagi"), List.of());
            assertThat(packList).extracting(PackResponse::lastChangedByName).containsExactly("Ada Lovelace", null);
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(ORGANIZATION,
                    Set.of(currentVersion.getProposedBy()));
        }

        @Test
        @DisplayName("Two packs whose current versions the same person proposed both carry the name, read once")
        void samePersonOnTwoPacks_isLookedUpOnce() {
            // Arrange
            // Ada proposed the current version of both packs.
            Pack backend = aPack();
            Pack frontend = aPack();
            Version backendVersion = aCurrentVersion(backend.getCurrentVersionId());
            Version frontendVersion = Version.builder()
                    .id(frontend.getCurrentVersionId())
                    .organizationId(ORGANIZATION)
                    .proposedBy(backendVersion.getProposedBy())
                    .decidedAt(Instant.parse("2026-12-19T08:30:00Z"))
                    .build();
            UUID ada = backendVersion.getProposedBy();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(ada)))
                    .thenReturn(Map.of(ada, "Ada Lovelace"));

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(backend, frontend), Map.of(),
                    List.of(backendVersion, frontendVersion));

            // Assert: both rows name Ada, and her name was read in one lookup.
            assertThat(packList).extracting(PackResponse::lastChangedByName)
                    .containsExactly("Ada Lovelace", "Ada Lovelace");
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(ada));
        }
    }

    @Nested
    @DisplayName("Describing a pack with the repositories that compose it")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field of the pack, its folders and its repositories reach the detail")
        void pack_mapsEveryField() {
            // Arrange: a pack mounted in one folder of one repository.
            Pack pack = aPack();
            PackRepositoryResponse repository = PackRepositoryResponse.builder().id(UUID.randomUUID()).name("kagi").build();

            // Act: the pack is opened.
            PackDetailResponse packDetail = mapper.toDetailResponse(pack, List.of("projects/kagi"), List.of(repository));

            // Assert: every field carries its value.
            assertThat(packDetail.id()).isEqualTo(pack.getId());
            assertThat(packDetail.name()).isEqualTo("backend");
            assertThat(packDetail.description()).isEqualTo("Java conventions shared by every backend repository");
            assertThat(packDetail.parentPackId()).isEqualTo(pack.getParentPackId());
            assertThat(packDetail.currentVersionId()).isEqualTo(pack.getCurrentVersionId());
            assertThat(packDetail.required()).isTrue();
            assertThat(packDetail.mountPaths()).containsExactly("projects/kagi");
            assertThat(packDetail.createdAt()).isEqualTo(Instant.parse("2026-10-23T09:15:00Z"));
            assertThat(packDetail.updatedAt()).isEqualTo(Instant.parse("2026-11-02T10:00:00Z"));
            assertThat(packDetail.deletedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
            assertThat(packDetail.repositories()).containsExactly(repository);
        }
    }

    @Nested
    @DisplayName("Changing a pack's name and description")
    class UpdateEntity {

        @Test
        @DisplayName("The name and the description are written as given")
        void request_writesNameAndDescription() {
            // Arrange: a pack and a request that renames it and rewrites its description.
            Pack pack = aPack();

            // Act: the update is applied.
            mapper.updateEntity(pack, new PackUpdateRequest("family-java", "Java shared by every family"));

            // Assert: both fields carry the new values.
            assertThat(pack.getName()).isEqualTo("family-java");
            assertThat(pack.getDescription()).isEqualTo("Java shared by every family");
        }

        @Test
        @DisplayName("A request without a description removes it")
        void requestWithoutDescription_removesIt() {
            // Arrange: a pack with a description and a request that leaves it out.
            Pack pack = aPack();

            // Act: the update is applied.
            mapper.updateEntity(pack, new PackUpdateRequest("backend", null));

            // Assert: the description is gone.
            assertThat(pack.getDescription()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing a repository that composes a pack")
    class ToRepositoryResponse {

        @Test
        @DisplayName("Every field of the repository, its folder and its latest release number reach the row")
        void repository_mapsEveryField() {
            // Arrange: an active repository that mounts the pack in a folder and has seven releases.
            RepositoryResponse repository = new RepositoryResponse(UUID.randomUUID(), "kagi", "github.com/o/kagi", null,
                    RepositoryStatus.ACTIVE, null, null);

            // Act: the repository row is built.
            PackRepositoryResponse repositoryRow = mapper.toRepositoryResponse(repository, "projects/kagi", 7);

            // Assert: every field carries its value.
            assertThat(repositoryRow.id()).isEqualTo(repository.id());
            assertThat(repositoryRow.name()).isEqualTo("kagi");
            assertThat(repositoryRow.remoteUrl()).isEqualTo("github.com/o/kagi");
            assertThat(repositoryRow.status()).isEqualTo(RepositoryStatus.ACTIVE);
            assertThat(repositoryRow.rootPath()).isEqualTo("projects/kagi");
            assertThat(repositoryRow.latestReleaseNumber()).isEqualTo(7);
        }
    }
}
