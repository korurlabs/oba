package com.korur.oba.apps.kaya.pack.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.pack.dto.request.PackUpdateRequest;
import com.korur.oba.apps.kaya.pack.dto.response.PackDetailResponse;
import com.korur.oba.apps.kaya.pack.dto.response.PackRepositoryResponse;
import com.korur.oba.apps.kaya.pack.dto.response.PackResponse;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;

/**
 * Purpose:
 * Pins every field of the pack responses, the pack detail and its repository rows, and the fields a
 * pack update writes, so a field left out of a mapping fails here.
 *
 * Bigger picture:
 * The mapper reads nothing itself: the folders and current versions a test passes in are the only
 * values from other domains, so no query service is mocked.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Mapping a pack")
class PackMapperUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();

    private final PackMapper mapper = new PackMapper();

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
    private static VersionResponse aCurrentVersion(UUID versionId) {
        return VersionResponse.builder()
                .id(versionId)
                .proposedBy(UUID.randomUUID())
                .decidedAt(Instant.parse("2026-12-18T14:02:00Z"))
                .proposedByName("Ada Lovelace")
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
        @DisplayName("Packs keep the given order, with empty folders and no last change")
        void packs_keepTheirOrderWithoutFoldersOrLastChange() {
            // Arrange: two packs, the first with an approved version.
            Pack backend = aPack();
            Pack frontend = aPackWithoutVersion("frontend");

            // Act: the packs are described.
            List<PackResponse> packList = mapper.toResponses(List.of(backend, frontend));

            // Assert: the order is kept, and neither pack has folders or a last change.
            assertThat(packList).extracting(PackResponse::id).containsExactly(backend.getId(), frontend.getId());
            assertThat(packList).extracting(PackResponse::mountPaths).containsExactly(List.of(), List.of());
            assertThat(packList).extracting(PackResponse::lastChangedAt).containsExactly(null, null);
        }
    }

    @Nested
    @DisplayName("Describing the pack list with folders and last changes")
    class ToListResponses {

        @Test
        @DisplayName("Every field of the pack, its folders and its current version's decision reach the response")
        void packWithFoldersAndAVersion_mapsEveryField() {
            // Arrange: a pack mounted in one folder whose current version Ada proposed.
            Pack pack = aPack();
            VersionResponse currentVersion = aCurrentVersion(pack.getCurrentVersionId());

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(pack),
                    Map.of(pack.getId(), List.of("projects/kagi")), Map.of(currentVersion.id(), currentVersion));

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
            assertThat(packResponse.lastChangedBy()).isEqualTo(currentVersion.proposedBy());
            assertThat(packResponse.lastChangedByName()).isEqualTo("Ada Lovelace");
        }

        @Test
        @DisplayName("A pack without an approved version or folders shows an empty list and no last change")
        void packWithoutVersionOrFolders_showsNothingExtra() {
            // Arrange: a new pack that no repository mounts in a folder.
            Pack pack = aPackWithoutVersion("frontend");

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(pack), Map.of(), Map.of());

            // Assert: the folders are empty and the last change is empty.
            PackResponse packResponse = packList.getFirst();
            assertThat(packResponse.mountPaths()).isEmpty();
            assertThat(packResponse.lastChangedAt()).isNull();
            assertThat(packResponse.lastChangedBy()).isNull();
            assertThat(packResponse.lastChangedByName()).isNull();
        }

        @Test
        @DisplayName("A current version that was not read leaves the last change empty")
        void unreadCurrentVersion_leavesTheLastChangeEmpty() {
            // Arrange: a pack whose current version is missing from what was read.
            Pack pack = aPack();

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(pack), Map.of(), Map.of());

            // Assert: the pack is listed without a last change.
            assertThat(packList.getFirst().id()).isEqualTo(pack.getId());
            assertThat(packList.getFirst().lastChangedAt()).isNull();
            assertThat(packList.getFirst().lastChangedByName()).isNull();
        }

        @Test
        @DisplayName("Packs keep the given order, each with its own folders and last change")
        void severalPacks_keepTheirOrderWithTheirOwnValues() {
            // Arrange: two packs, the first mounted and versioned, the second neither.
            Pack backend = aPack();
            Pack frontend = aPackWithoutVersion("frontend");
            VersionResponse currentVersion = aCurrentVersion(backend.getCurrentVersionId());

            // Act: the pack list is described.
            List<PackResponse> packList = mapper.toListResponses(List.of(backend, frontend),
                    Map.of(backend.getId(), List.of("projects/kagi")), Map.of(currentVersion.id(), currentVersion));

            // Assert: the order is kept, and only the backend shows a folder and a last change.
            assertThat(packList).extracting(PackResponse::id).containsExactly(backend.getId(), frontend.getId());
            assertThat(packList).extracting(PackResponse::mountPaths)
                    .containsExactly(List.of("projects/kagi"), List.of());
            assertThat(packList).extracting(PackResponse::lastChangedByName).containsExactly("Ada Lovelace", null);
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
