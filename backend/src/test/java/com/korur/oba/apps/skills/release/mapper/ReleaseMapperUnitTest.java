package com.korur.oba.apps.skills.release.mapper;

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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.dto.internal.ComposedFileInternal;
import com.korur.oba.apps.skills.release.dto.response.EffectiveItemResponse;
import com.korur.oba.apps.skills.release.dto.response.EffectiveOverrideResponse;
import com.korur.oba.apps.skills.release.dto.response.PackParentResponse;
import com.korur.oba.apps.skills.release.dto.response.PackRequiredResponse;
import com.korur.oba.apps.skills.release.dto.response.ReleaseDetailResponse;
import com.korur.oba.apps.skills.release.dto.response.ReleaseResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryPackEntryResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryPackResponse;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.enums.ItemLock;
import com.korur.oba.apps.skills.release.enums.OverrideStatus;
import com.korur.oba.apps.skills.render.enums.EntityKind;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.signing.dto.embedded.SignedManifest;
import com.korur.oba.apps.skills.signing.dto.embedded.SignedManifestFile;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.service.VersionQueryService;

/**
 * Purpose:
 * Pins every field of the release responses, the repository pack and connect answers, the pack flag
 * answers, the effective config values, the stored entries and the signed document, so a field left
 * out of a mapping fails here.
 *
 * Bigger picture:
 * The cause versions come from a mocked {@link VersionQueryService}, the pack names from a mocked
 * {@link PackQueryService} and the proposer names from a mocked {@link SkillsUserQueryService}, so a
 * test chooses what they hold and checks that a list reads each once.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping a release, its composition and its signed document")
class ReleaseMapperUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();

    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    private ReleaseMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new ReleaseMapper(versionQueryService, packQueryService, skillsUserQueryService);
    }

    // A stored entry of a guardrail with deny rules, every field set.
    private static ReleaseEntry aGuardrailEntry() {
        return ReleaseEntry.builder()
                .path(".agents/rules/core.md")
                .sha256("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
                .mode(FileMode.FILE)
                .target("../shared/core.md")
                .size(42)
                .alwaysOn(true)
                .ownerId(UUID.randomUUID())
                .versionId(UUID.randomUUID())
                .overridesPath(".agents/rules/base.md")
                .narrowedBy(UUID.randomUUID())
                .deny(List.of("Bash(rm -rf *)"))
                .build();
    }

    // A release with every field set, delivering two paths.
    private static Release aRelease(UUID causeVersionId) {
        return Release.builder()
                .id(UUID.randomUUID())
                .repositoryId(UUID.randomUUID())
                .number(7)
                .causeVersionId(causeVersionId)
                .manifest(List.of(aGuardrailEntry(), aGuardrailEntry()))
                .packVersions(List.of(new PackVersionEntry(UUID.randomUUID(), UUID.randomUUID(), "projects/kagi")))
                .manifestSha256("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae")
                .signature("c2lnbmF0dXJl")
                .keyId("skills-2026-10")
                .createdAt(Instant.parse("2026-12-18T15:00:00Z"))
                .build();
    }

    // Version 3 of the given pack, proposed by Ada.
    private static Version aCauseVersion(UUID packId) {
        return Version.builder()
                .id(UUID.randomUUID())
                .organizationId(ORGANIZATION)
                .packId(packId)
                .number(3)
                .proposedBy(UUID.randomUUID())
                .build();
    }

    // A pack with the given name.
    private static Pack aPack(String name) {
        return Pack.builder()
                .id(UUID.randomUUID())
                .organizationId(ORGANIZATION)
                .name(name)
                .parentPackId(UUID.randomUUID())
                .currentVersionId(UUID.randomUUID())
                .required(true)
                .createdAt(Instant.parse("2026-10-23T09:15:00Z"))
                .updatedAt(Instant.parse("2026-11-02T10:00:00Z"))
                .build();
    }

    @Nested
    @DisplayName("Describing the releases of a list with their causes")
    class ToResponses {

        @Test
        @DisplayName("Every field of the release and its cause version's pack, number and proposer reach the response")
        void releaseWithACause_mapsEveryField() {
            // Arrange
            // Ada proposed version 3 of the backend pack, which caused release 7.
            Pack backend = aPack("backend");
            Version cause = aCauseVersion(backend.getId());
            Release release = aRelease(cause.getId());
            when(versionQueryService.getEntitiesByIds(ORGANIZATION, Set.of(cause.getId()))).thenReturn(List.of(cause));
            when(packQueryService.getEntitiesByIds(ORGANIZATION, Set.of(backend.getId()))).thenReturn(List.of(backend));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(cause.getProposedBy())))
                    .thenReturn(Map.of(cause.getProposedBy(), "Ada Lovelace"));

            // Act: the release list is described.
            List<ReleaseResponse> releaseList = mapper.toResponses(ORGANIZATION, List.of(release));

            // Assert: every field carries its value.
            ReleaseResponse releaseResponse = releaseList.getFirst();
            assertThat(releaseResponse.id()).isEqualTo(release.getId());
            assertThat(releaseResponse.repositoryId()).isEqualTo(release.getRepositoryId());
            assertThat(releaseResponse.number()).isEqualTo(7);
            assertThat(releaseResponse.causeVersionId()).isEqualTo(cause.getId());
            assertThat(releaseResponse.manifestSha256())
                    .isEqualTo("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae");
            assertThat(releaseResponse.keyId()).isEqualTo("skills-2026-10");
            assertThat(releaseResponse.fileCount()).isEqualTo(2);
            assertThat(releaseResponse.createdAt()).isEqualTo(Instant.parse("2026-12-18T15:00:00Z"));
            assertThat(releaseResponse.causePackId()).isEqualTo(backend.getId());
            assertThat(releaseResponse.causePackName()).isEqualTo("backend");
            assertThat(releaseResponse.causeVersionNumber()).isEqualTo(3);
            assertThat(releaseResponse.causeVersionProposedBy()).isEqualTo(cause.getProposedBy());
            assertThat(releaseResponse.causeVersionProposedByName()).isEqualTo("Ada Lovelace");
        }

        @Test
        @DisplayName("A release whose cause version was not found is listed without a cause")
        void unreadCause_leavesTheCauseEmpty() {
            // Arrange: the version the release points at is not found.
            Release release = aRelease(UUID.randomUUID());

            // Act: the release list is described.
            List<ReleaseResponse> releaseList = mapper.toResponses(ORGANIZATION, List.of(release));

            // Assert: the release is listed, and every cause field is empty.
            ReleaseResponse releaseResponse = releaseList.getFirst();
            assertThat(releaseResponse.id()).isEqualTo(release.getId());
            assertThat(releaseResponse.causePackId()).isNull();
            assertThat(releaseResponse.causePackName()).isNull();
            assertThat(releaseResponse.causeVersionNumber()).isNull();
            assertThat(releaseResponse.causeVersionProposedBy()).isNull();
            assertThat(releaseResponse.causeVersionProposedByName()).isNull();
        }

        @Test
        @DisplayName("Releases keep the given order, and a shared cause, its pack and its proposer are each read once")
        void releasesSharingACause_keepTheirOrderAndReadTheCauseOnce() {
            // Arrange
            // Releases 7 of two repositories rest on the same version of the backend pack.
            Pack backend = aPack("backend");
            Version cause = aCauseVersion(backend.getId());
            Release first = aRelease(cause.getId());
            Release second = aRelease(cause.getId());
            when(versionQueryService.getEntitiesByIds(ORGANIZATION, Set.of(cause.getId()))).thenReturn(List.of(cause));
            when(packQueryService.getEntitiesByIds(ORGANIZATION, Set.of(backend.getId()))).thenReturn(List.of(backend));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(cause.getProposedBy())))
                    .thenReturn(Map.of(cause.getProposedBy(), "Ada Lovelace"));

            // Act: the release list is described.
            List<ReleaseResponse> releaseList = mapper.toResponses(ORGANIZATION, List.of(first, second));

            // Assert: the order is kept, both name the pack and the proposer, and each was read once.
            assertThat(releaseList).extracting(ReleaseResponse::id).containsExactly(first.getId(), second.getId());
            assertThat(releaseList).extracting(ReleaseResponse::causePackName).containsExactly("backend", "backend");
            assertThat(releaseList).extracting(ReleaseResponse::causeVersionProposedByName)
                    .containsExactly("Ada Lovelace", "Ada Lovelace");
            verify(versionQueryService, times(1)).getEntitiesByIds(ORGANIZATION, Set.of(cause.getId()));
            verify(packQueryService, times(1)).getEntitiesByIds(ORGANIZATION, Set.of(backend.getId()));
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(ORGANIZATION,
                    Set.of(cause.getProposedBy()));
        }
    }

    @Nested
    @DisplayName("Opening one release")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field of the release, its paths and its pack versions reach the detail")
        void release_mapsEveryField() {
            // Arrange: a release delivering two paths.
            Release release = aRelease(UUID.randomUUID());

            // Act: the release is opened.
            ReleaseDetailResponse releaseDetail = mapper.toDetailResponse(release);

            // Assert: every field carries its value.
            assertThat(releaseDetail.id()).isEqualTo(release.getId());
            assertThat(releaseDetail.repositoryId()).isEqualTo(release.getRepositoryId());
            assertThat(releaseDetail.number()).isEqualTo(7);
            assertThat(releaseDetail.causeVersionId()).isEqualTo(release.getCauseVersionId());
            assertThat(releaseDetail.manifestSha256())
                    .isEqualTo("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae");
            assertThat(releaseDetail.signature()).isEqualTo("c2lnbmF0dXJl");
            assertThat(releaseDetail.keyId()).isEqualTo("skills-2026-10");
            assertThat(releaseDetail.fileCount()).isEqualTo(2);
            assertThat(releaseDetail.createdAt()).isEqualTo(Instant.parse("2026-12-18T15:00:00Z"));
            assertThat(releaseDetail.files()).isEqualTo(release.getManifest());
            assertThat(releaseDetail.packVersions()).isEqualTo(release.getPackVersions());
        }
    }

    @Nested
    @DisplayName("Describing the packs of a repository and its latest release")
    class ToPackResponse {

        @Test
        @DisplayName("The repository, its packs and its latest release without a cause reach the answer")
        void repositoryWithARelease_mapsEveryField() {
            // Arrange: a repository composing one pack, with release 7.
            Release release = aRelease(UUID.randomUUID());
            RepositoryPackEntryResponse pack = RepositoryPackEntryResponse.builder().id(UUID.randomUUID()).name("kagi").build();

            // Act: the repository's packs are described.
            RepositoryPackResponse repositoryPacks = mapper.toPackResponse(release.getRepositoryId(), List.of(pack), release);

            // Assert: every field carries its value, and the release names no cause.
            assertThat(repositoryPacks.repositoryId()).isEqualTo(release.getRepositoryId());
            assertThat(repositoryPacks.packs()).containsExactly(pack);
            ReleaseResponse latestRelease = repositoryPacks.release();
            assertThat(latestRelease.id()).isEqualTo(release.getId());
            assertThat(latestRelease.repositoryId()).isEqualTo(release.getRepositoryId());
            assertThat(latestRelease.number()).isEqualTo(7);
            assertThat(latestRelease.causeVersionId()).isEqualTo(release.getCauseVersionId());
            assertThat(latestRelease.manifestSha256())
                    .isEqualTo("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae");
            assertThat(latestRelease.keyId()).isEqualTo("skills-2026-10");
            assertThat(latestRelease.fileCount()).isEqualTo(2);
            assertThat(latestRelease.createdAt()).isEqualTo(Instant.parse("2026-12-18T15:00:00Z"));
            assertThat(latestRelease.causePackId()).isNull();
            assertThat(latestRelease.causePackName()).isNull();
            assertThat(latestRelease.causeVersionNumber()).isNull();
            assertThat(latestRelease.causeVersionProposedBy()).isNull();
            assertThat(latestRelease.causeVersionProposedByName()).isNull();
        }

        @Test
        @DisplayName("A repository without a release has no release in the answer")
        void repositoryWithoutARelease_hasNoRelease() {
            // Arrange: a repository whose packs have no approved version yet.
            UUID repositoryId = UUID.randomUUID();

            // Act: the repository's packs are described.
            RepositoryPackResponse repositoryPacks = mapper.toPackResponse(repositoryId, List.of(), null);

            // Assert: the answer has no release.
            assertThat(repositoryPacks.repositoryId()).isEqualTo(repositoryId);
            assertThat(repositoryPacks.packs()).isEmpty();
            assertThat(repositoryPacks.release()).isNull();
        }
    }

    @Nested
    @DisplayName("Answering the connection of a repository")
    class ToCreateResponse {

        @Test
        @DisplayName("A connected repository and its first release reach the connect answer")
        void connectedRepository_mapsEveryField() {
            // Arrange: a repository just connected, with its first release.
            Release release = aRelease(UUID.randomUUID());
            RepositoryResponse repository = new RepositoryResponse(release.getRepositoryId(), "kagi", "github.com/o/kagi",
                    null, RepositoryStatus.ACTIVE, null, null);

            // Act: the connect answer is built.
            RepositoryCreateResponse connected = mapper.toCreateResponse(repository, release);

            // Assert: the repository and every field of the release, without a cause, are in the answer.
            assertThat(connected.repository()).isEqualTo(repository);
            ReleaseResponse firstRelease = connected.release();
            assertThat(firstRelease.id()).isEqualTo(release.getId());
            assertThat(firstRelease.repositoryId()).isEqualTo(release.getRepositoryId());
            assertThat(firstRelease.number()).isEqualTo(7);
            assertThat(firstRelease.causeVersionId()).isEqualTo(release.getCauseVersionId());
            assertThat(firstRelease.manifestSha256())
                    .isEqualTo("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae");
            assertThat(firstRelease.keyId()).isEqualTo("skills-2026-10");
            assertThat(firstRelease.fileCount()).isEqualTo(2);
            assertThat(firstRelease.createdAt()).isEqualTo(Instant.parse("2026-12-18T15:00:00Z"));
            assertThat(firstRelease.causePackId()).isNull();
            assertThat(firstRelease.causePackName()).isNull();
            assertThat(firstRelease.causeVersionNumber()).isNull();
            assertThat(firstRelease.causeVersionProposedBy()).isNull();
            assertThat(firstRelease.causeVersionProposedByName()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing a pack a repository composes")
    class ToPackEntry {

        @Test
        @DisplayName("Every field of a composed pack and its folder reach the pack entry")
        void composedPack_mapsEveryField() {
            // Arrange: a pack the repository mounts in a folder.
            Pack pack = aPack("kagi");

            // Act: the pack entry is built.
            RepositoryPackEntryResponse entry = mapper.toPackEntry(pack, "projects/kagi");

            // Assert: every field carries its value.
            assertThat(entry.id()).isEqualTo(pack.getId());
            assertThat(entry.name()).isEqualTo("kagi");
            assertThat(entry.parentPackId()).isEqualTo(pack.getParentPackId());
            assertThat(entry.currentVersionId()).isEqualTo(pack.getCurrentVersionId());
            assertThat(entry.required()).isTrue();
            assertThat(entry.rootPath()).isEqualTo("projects/kagi");
            assertThat(entry.createdAt()).isEqualTo(Instant.parse("2026-10-23T09:15:00Z"));
            assertThat(entry.updatedAt()).isEqualTo(Instant.parse("2026-11-02T10:00:00Z"));
        }
    }

    @Nested
    @DisplayName("Answering a pack made required or optional")
    class ToPackRequiredResponse {

        @Test
        @DisplayName("The pack, its required flag and the releases made reach the answer")
        void requiredChange_mapsEveryField() {
            // Arrange: a pack made required, which released three repositories.
            UUID packId = UUID.randomUUID();

            // Act: the answer is built.
            PackRequiredResponse answer = mapper.toPackRequiredResponse(packId, true, 3);

            // Assert: every field carries its value.
            assertThat(answer.packId()).isEqualTo(packId);
            assertThat(answer.required()).isTrue();
            assertThat(answer.releaseCount()).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Answering a pack moved under another parent")
    class ToPackParentResponse {

        @Test
        @DisplayName("The pack, its new parent and the releases made reach the answer")
        void parentChange_mapsEveryField() {
            // Arrange: a pack moved under another, which released two repositories.
            UUID packId = UUID.randomUUID();
            UUID parentPackId = UUID.randomUUID();

            // Act: the answer is built.
            PackParentResponse answer = mapper.toPackParentResponse(packId, parentPackId, 2);

            // Assert: every field carries its value.
            assertThat(answer.packId()).isEqualTo(packId);
            assertThat(answer.parentPackId()).isEqualTo(parentPackId);
            assertThat(answer.releaseCount()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("Describing one item of a pack's effective config")
    class ToEffectiveItem {

        @Test
        @DisplayName("Every value of an effective item reaches it")
        void effectiveItem_mapsEveryField() {
            // Arrange: an own rule that overrides a rule of the parent pack.
            UUID sourcePackId = UUID.randomUUID();
            UUID sourceVersionId = UUID.randomUUID();
            EffectiveOverrideResponse override = EffectiveOverrideResponse.builder().status(OverrideStatus.CURRENT).build();

            // Act: the item is built.
            EffectiveItemResponse item = mapper.toEffectiveItem(".agents/rules/core.md", EntityKind.RULE, sourcePackId,
                    sourceVersionId, true, ItemLock.GUARDRAIL, override);

            // Assert: every field carries its value.
            assertThat(item.path()).isEqualTo(".agents/rules/core.md");
            assertThat(item.kind()).isEqualTo(EntityKind.RULE);
            assertThat(item.sourcePackId()).isEqualTo(sourcePackId);
            assertThat(item.sourceVersionId()).isEqualTo(sourceVersionId);
            assertThat(item.own()).isTrue();
            assertThat(item.locked()).isEqualTo(ItemLock.GUARDRAIL);
            assertThat(item.override()).isEqualTo(override);
        }
    }

    @Nested
    @DisplayName("Describing how an item overrides its parent's")
    class ToEffectiveOverride {

        @Test
        @DisplayName("Every value of an override reaches it")
        void override_mapsEveryField() {
            // Arrange: an override made on version 2 of an item the parent has since moved to version 3.
            UUID basePackId = UUID.randomUUID();
            UUID baseVersionId = UUID.randomUUID();
            UUID parentVersionId = UUID.randomUUID();

            // Act: the override is built.
            EffectiveOverrideResponse override = mapper.toEffectiveOverride(basePackId, baseVersionId, 2, parentVersionId,
                    3, OverrideStatus.PARENT_UPDATED);

            // Assert: every field carries its value.
            assertThat(override.basePackId()).isEqualTo(basePackId);
            assertThat(override.baseVersionId()).isEqualTo(baseVersionId);
            assertThat(override.baseItemVersion()).isEqualTo(2);
            assertThat(override.parentVersionId()).isEqualTo(parentVersionId);
            assertThat(override.parentItemVersion()).isEqualTo(3);
            assertThat(override.status()).isEqualTo(OverrideStatus.PARENT_UPDATED);
        }
    }

    @Nested
    @DisplayName("Storing a composition as release entries")
    class ToEntries {

        @Test
        @DisplayName("Every field of a composed file reaches its stored entry, which carries no deny")
        void composedFile_mapsEveryField() {
            // Arrange
            // A composed file owned by a version and narrowed by a project, with every field set to its own
            // value, so a field the mapping leaves out or swaps fails here.
            UUID ownerId = UUID.randomUUID();
            UUID versionId = UUID.randomUUID();
            UUID narrowedBy = UUID.randomUUID();
            ComposedFileInternal file = new ComposedFileInternal(".claude/skills/review", FileMode.SYMLINK,
                    "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", 27,
                    "../../.agents/skills/review", true, ownerId, versionId, ".claude/skills/base", narrowedBy);

            // Act: the composition is turned into stored entries.
            List<ReleaseEntry> entries = mapper.toEntries(List.of(file));

            // Assert: every field carries its value, and deny is empty.
            ReleaseEntry entry = entries.getFirst();
            assertThat(entry.path()).isEqualTo(".claude/skills/review");
            assertThat(entry.sha256()).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
            assertThat(entry.mode()).isEqualTo(FileMode.SYMLINK);
            assertThat(entry.target()).isEqualTo("../../.agents/skills/review");
            assertThat(entry.size()).isEqualTo(27);
            assertThat(entry.alwaysOn()).isTrue();
            assertThat(entry.ownerId()).isEqualTo(ownerId);
            assertThat(entry.versionId()).isEqualTo(versionId);
            assertThat(entry.overridesPath()).isEqualTo(".claude/skills/base");
            assertThat(entry.narrowedBy()).isEqualTo(narrowedBy);
            assertThat(entry.deny()).isNull();
        }

        @Test
        @DisplayName("Composed files keep their order")
        void composedFiles_keepTheirOrder() {
            // Arrange: two composed files.
            ComposedFileInternal rule = new ComposedFileInternal("a.md", FileMode.FILE, "aa", 1, null, false, null, null,
                    null, null);
            ComposedFileInternal hook = new ComposedFileInternal("b.sh", FileMode.EXECUTABLE, "bb", 2, null, false, null,
                    null, null, null);

            // Act: the composition is turned into stored entries.
            List<ReleaseEntry> entries = mapper.toEntries(List.of(rule, hook));

            // Assert: the order is kept.
            assertThat(entries).extracting(ReleaseEntry::path).containsExactly("a.md", "b.sh");
        }
    }

    @Nested
    @DisplayName("Building the document a release is signed over")
    class ToSignedManifest {

        @Test
        @DisplayName("The release values and the signed part of every stored entry reach the signed document")
        void storedEntries_mapEveryFieldOfTheSignedDocument() {
            // Arrange: a stored guardrail entry with deny rules.
            ReleaseEntry entry = aGuardrailEntry();

            // Act: the document is built.
            SignedManifest manifest = mapper.toSignedManifest(ORGANIZATION.toString(), "github.com/o/kagi", 7,
                    "2026-12-18T15:00:00.000Z", List.of(entry));

            // Assert: every field carries its value, and the mode is signed by its name.
            assertThat(manifest.organization()).isEqualTo(ORGANIZATION.toString());
            assertThat(manifest.remoteUrl()).isEqualTo("github.com/o/kagi");
            assertThat(manifest.number()).isEqualTo(7);
            assertThat(manifest.createdAt()).isEqualTo("2026-12-18T15:00:00.000Z");
            SignedManifestFile signedFile = manifest.files().getFirst();
            assertThat(signedFile.path()).isEqualTo(".agents/rules/core.md");
            assertThat(signedFile.sha256()).isEqualTo("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08");
            assertThat(signedFile.mode()).isEqualTo("FILE");
            assertThat(signedFile.target()).isEqualTo("../shared/core.md");
            assertThat(signedFile.alwaysOn()).isTrue();
            assertThat(signedFile.deny()).containsExactly("Bash(rm -rf *)");
        }

        @Test
        @DisplayName("A stored entry without a mode is signed without one")
        void entryWithoutMode_isSignedWithoutOne() {
            // Arrange: a stored entry that carries no mode.
            ReleaseEntry entry = ReleaseEntry.builder().path("a.md").sha256("aa").build();

            // Act: the document is built.
            SignedManifest manifest = mapper.toSignedManifest(ORGANIZATION.toString(), "github.com/o/kagi", 1,
                    "2026-12-18T15:00:00.000Z", List.of(entry));

            // Assert: the signed file has no mode.
            assertThat(manifest.files().getFirst().mode()).isNull();
        }
    }
}
