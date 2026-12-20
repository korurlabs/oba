package com.korur.oba.apps.kaya.version.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.enums.EntityKind;
import com.korur.oba.apps.kaya.render.enums.FileEncoding;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.version.dto.embedded.DeliveredFile;
import com.korur.oba.apps.kaya.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.kaya.version.dto.embedded.RebaseConflict;
import com.korur.oba.apps.kaya.version.dto.response.DraftFileSaveResponse;
import com.korur.oba.apps.kaya.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionDetailResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionFileContentResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionFileResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.FileChange;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;

/**
 * Purpose:
 * Pins every field of the version responses, of the file rows and of the file history, diff and
 * conflict values, so a field left out of a mapping fails here.
 *
 * Bigger picture:
 * The proposers' names come from a mocked {@link KayaUserQueryService}, so a test chooses who exists
 * and checks that a list names its proposers in one lookup.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping a version and its files")
class VersionMapperUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();

    private static final UUID BASE_VERSION_ID = UUID.randomUUID();

    private static final byte[] RULE_CONTENT = "Every answer is short.\n".getBytes(StandardCharsets.UTF_8);

    @Mock
    private KayaUserQueryService kayaUserQueryService;

    private VersionMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new VersionMapper(kayaUserQueryService);
    }

    // An approved version with every field set to a distinct value, built on an earlier version.
    private static Version aVersion() {
        return Version.builder()
                .id(UUID.randomUUID())
                .createdAt(Instant.parse("2026-12-18T08:00:00Z"))
                .updatedAt(Instant.parse("2026-12-19T08:00:00Z"))
                .organizationId(ORGANIZATION)
                .packId(UUID.randomUUID())
                .number(7)
                .status(VersionStatus.APPROVED)
                .baseVersion(Version.builder().id(BASE_VERSION_ID).build())
                .proposedBy(UUID.randomUUID())
                .source(VersionSource.CLI)
                .reason("Shorter answers")
                .executableChange(true)
                .manifestSha256("manifest-sha")
                .submittedAt(Instant.parse("2026-12-18T09:00:00Z"))
                .decidedAt(Instant.parse("2026-12-18T10:00:00Z"))
                .build();
    }

    // An owner's first version: the same values, but no base to build on.
    private static Version aFirstVersion() {
        Version version = aVersion();
        version.setBaseVersion(null);
        return version;
    }

    // An executable rule file with content, an override and the entity that renders it.
    private static RenderedFile anExecutableFile() {
        return new RenderedFile(".agents/hooks/check.sh", FileMode.EXECUTABLE, null, RULE_CONTENT, "file-sha",
                UUID.randomUUID(), ".agents/hooks/base.sh", EntityKind.HOOK, UUID.randomUUID());
    }

    // A link: it stores its target and has no content.
    private static RenderedFile aLink() {
        return new RenderedFile("CLAUDE.md", FileMode.SYMLINK, "AGENTS.md", null, null, null, null,
                EntityKind.AGENTS_FILE, UUID.randomUUID());
    }

    // A plain file with the given path and mode.
    private static RenderedFile aFile(String path, FileMode mode) {
        return new RenderedFile(path, mode, null, RULE_CONTENT, path + "-sha", UUID.randomUUID(), null,
                EntityKind.RULE, UUID.randomUUID());
    }

    @Nested
    @DisplayName("Describing versions with who proposed them and what they build on")
    class ToResponses {

        @Test
        @DisplayName("Every field of the version, its proposer's name and its base number reach the response")
        void fullVersion_mapsEveryField() {
            // Arrange
            // A version with every field set, built on version 6, proposed by Ada.
            Version version = aVersion();
            when(kayaUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(version.getProposedBy())))
                    .thenReturn(Map.of(version.getProposedBy(), "Ada Lovelace"));

            // Act: the version is described with the number of its base.
            List<VersionResponse> versionList = mapper.toResponses(List.of(version), Map.of(BASE_VERSION_ID, 6));

            // Assert: every field carries its value.
            VersionResponse versionResponse = versionList.getFirst();
            assertThat(versionResponse.id()).isEqualTo(version.getId());
            assertThat(versionResponse.packId()).isEqualTo(version.getPackId());
            assertThat(versionResponse.number()).isEqualTo(7);
            assertThat(versionResponse.status()).isEqualTo(VersionStatus.APPROVED);
            assertThat(versionResponse.baseVersionId()).isEqualTo(BASE_VERSION_ID);
            assertThat(versionResponse.proposedBy()).isEqualTo(version.getProposedBy());
            assertThat(versionResponse.source()).isEqualTo(VersionSource.CLI);
            assertThat(versionResponse.reason()).isEqualTo("Shorter answers");
            assertThat(versionResponse.executableChange()).isTrue();
            assertThat(versionResponse.manifestSha256()).isEqualTo("manifest-sha");
            assertThat(versionResponse.submittedAt()).isEqualTo(Instant.parse("2026-12-18T09:00:00Z"));
            assertThat(versionResponse.decidedAt()).isEqualTo(Instant.parse("2026-12-18T10:00:00Z"));
            assertThat(versionResponse.createdAt()).isEqualTo(Instant.parse("2026-12-18T08:00:00Z"));
            assertThat(versionResponse.updatedAt()).isEqualTo(Instant.parse("2026-12-19T08:00:00Z"));
            assertThat(versionResponse.proposedByName()).isEqualTo("Ada Lovelace");
            assertThat(versionResponse.baseVersionNumber()).isEqualTo(6);
        }

        @Test
        @DisplayName("The approver is left empty, for the reviews to fill in")
        void anyVersion_leavesTheApproverEmpty() {
            // Arrange: an approved version.
            Version version = aVersion();

            // Act: the version is described.
            List<VersionResponse> versionList = mapper.toResponses(List.of(version), Map.of(BASE_VERSION_ID, 6));

            // Assert: neither the approver nor the approver's name is set.
            assertThat(versionList.getFirst().approvedBy()).isNull();
            assertThat(versionList.getFirst().approvedByName()).isNull();
        }

        @Test
        @DisplayName("A first version has no base version")
        void firstVersion_hasNoBaseVersion() {
            // Arrange: a version that builds on nothing.
            Version version = aFirstVersion();

            // Act: the version is described without base numbers.
            List<VersionResponse> versionList = mapper.toResponses(List.of(version), Map.of());

            // Assert: the base version id and number are empty.
            assertThat(versionList.getFirst().baseVersionId()).isNull();
            assertThat(versionList.getFirst().baseVersionNumber()).isNull();
        }

        @Test
        @DisplayName("A proposer who left the platform keeps both the id and the name")
        void proposerWhoLeft_keepsTheName() {
            // Arrange
            // Ada proposed the version and has left the platform since; the lookup that keeps people
            // who left still names her.
            Version version = aVersion();
            when(kayaUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(version.getProposedBy())))
                    .thenReturn(Map.of(version.getProposedBy(), "Ada Lovelace"));

            // Act: the version is described.
            List<VersionResponse> versionList = mapper.toResponses(List.of(version), Map.of(BASE_VERSION_ID, 6));

            // Assert: the id and the name both stay, and the lookup that drops people who left is not used.
            assertThat(versionList.getFirst().proposedBy()).isEqualTo(version.getProposedBy());
            assertThat(versionList.getFirst().proposedByName()).isEqualTo("Ada Lovelace");
            verify(kayaUserQueryService, never()).getDisplayNames(any(), anyCollection());
        }

        @Test
        @DisplayName("Versions keep the given order, and a person who proposed several is named in one lookup")
        void versionsOfOneProposer_keepTheirOrderAndAreNamedInOneLookup() {
            // Arrange
            // Ada proposed version 7 and, before it, its base.
            Version newer = aVersion();
            Version older = aFirstVersion();
            older.setProposedBy(newer.getProposedBy());
            when(kayaUserQueryService.getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(newer.getProposedBy())))
                    .thenReturn(Map.of(newer.getProposedBy(), "Ada Lovelace"));

            // Act: the list is described, newest first.
            List<VersionResponse> versionList = mapper.toResponses(List.of(newer, older), Map.of(BASE_VERSION_ID, 6));

            // Assert: the order is kept, both show Ada's name, and the names were read once.
            assertThat(versionList).extracting(VersionResponse::id).containsExactly(newer.getId(), older.getId());
            assertThat(versionList).extracting(VersionResponse::proposedByName)
                    .containsExactly("Ada Lovelace", "Ada Lovelace");
            verify(kayaUserQueryService, times(1)).getDisplayNamesIncludingDeleted(ORGANIZATION, Set.of(newer.getProposedBy()));
        }

        @Test
        @DisplayName("An empty list names nobody and reads no names")
        void emptyList_readsNoNames() {
            // Arrange: a page without versions.
            List<Version> noVersions = List.of();

            // Act: the empty page is described.
            List<VersionResponse> versionList = mapper.toResponses(noVersions, Map.of());

            // Assert: the list is empty and no name was read.
            assertThat(versionList).isEmpty();
            verifyNoInteractions(kayaUserQueryService);
        }
    }

    @Nested
    @DisplayName("Opening a version with its file list")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field of the version and its file list reach the response")
        void fullVersion_mapsEveryFieldAndTheFiles() {
            // Arrange: a version with every field set, and its file list.
            Version version = aVersion();
            List<VersionFileResponse> files = List.of(mapper.toFileResponse(anExecutableFile()));

            // Act: the version is opened.
            VersionDetailResponse versionDetail = mapper.toDetailResponse(version, files);

            // Assert: every field carries its value.
            assertThat(versionDetail.id()).isEqualTo(version.getId());
            assertThat(versionDetail.packId()).isEqualTo(version.getPackId());
            assertThat(versionDetail.number()).isEqualTo(7);
            assertThat(versionDetail.status()).isEqualTo(VersionStatus.APPROVED);
            assertThat(versionDetail.baseVersionId()).isEqualTo(BASE_VERSION_ID);
            assertThat(versionDetail.proposedBy()).isEqualTo(version.getProposedBy());
            assertThat(versionDetail.source()).isEqualTo(VersionSource.CLI);
            assertThat(versionDetail.reason()).isEqualTo("Shorter answers");
            assertThat(versionDetail.executableChange()).isTrue();
            assertThat(versionDetail.manifestSha256()).isEqualTo("manifest-sha");
            assertThat(versionDetail.submittedAt()).isEqualTo(Instant.parse("2026-12-18T09:00:00Z"));
            assertThat(versionDetail.decidedAt()).isEqualTo(Instant.parse("2026-12-18T10:00:00Z"));
            assertThat(versionDetail.createdAt()).isEqualTo(Instant.parse("2026-12-18T08:00:00Z"));
            assertThat(versionDetail.updatedAt()).isEqualTo(Instant.parse("2026-12-19T08:00:00Z"));
            assertThat(versionDetail.files()).isEqualTo(files);
        }

        @Test
        @DisplayName("A first version has no base version")
        void firstVersion_hasNoBaseVersion() {
            // Arrange: a version that builds on nothing.
            Version version = aFirstVersion();

            // Act: the version is opened.
            VersionDetailResponse versionDetail = mapper.toDetailResponse(version, List.of());

            // Assert: the base version id is empty.
            assertThat(versionDetail.baseVersionId()).isNull();
        }
    }

    @Nested
    @DisplayName("Listing one file of a version")
    class ToFileResponse {

        @Test
        @DisplayName("Every field of the file reaches its row, with its content length as the size")
        void file_mapsEveryFieldWithItsSize() {
            // Arrange: an executable file with content and an override.
            RenderedFile file = anExecutableFile();

            // Act: the file is listed.
            VersionFileResponse fileRow = mapper.toFileResponse(file);

            // Assert: every field carries its value.
            assertThat(fileRow.path()).isEqualTo(".agents/hooks/check.sh");
            assertThat(fileRow.sha256()).isEqualTo("file-sha");
            assertThat(fileRow.mode()).isEqualTo(FileMode.EXECUTABLE);
            assertThat(fileRow.size()).isEqualTo(RULE_CONTENT.length);
            assertThat(fileRow.symlinkTarget()).isNull();
            assertThat(fileRow.overridesPath()).isEqualTo(".agents/hooks/base.sh");
        }

        @Test
        @DisplayName("A link shows its target and has no size")
        void link_showsItsTargetWithoutSize() {
            // Arrange: a link without content.
            RenderedFile link = aLink();

            // Act: the link is listed.
            VersionFileResponse fileRow = mapper.toFileResponse(link);

            // Assert: the target is shown and the size is empty.
            assertThat(fileRow.symlinkTarget()).isEqualTo("AGENTS.md");
            assertThat(fileRow.size()).isNull();
        }
    }

    @Nested
    @DisplayName("Listing the files of a version")
    class ToFileResponses {

        @Test
        @DisplayName("Each file becomes one row, in the order the render gives them")
        void files_becomeRowsInOrder() {
            // Arrange: three files in render order.
            List<RenderedFile> files = List.of(aFile("b.md", FileMode.FILE), aFile("a.md", FileMode.FILE), aLink());

            // Act: the files are listed.
            List<VersionFileResponse> fileRows = mapper.toFileResponses(files);

            // Assert: one row per file, in the same order.
            assertThat(fileRows).extracting(VersionFileResponse::path).containsExactly("b.md", "a.md", "CLAUDE.md");
        }
    }

    @Nested
    @DisplayName("Keeping what a delivery compares of a file")
    class ToDeliveredFile {

        @Test
        @DisplayName("The hash, the mode and the link target are kept")
        void file_keepsHashModeAndTarget() {
            // Arrange: a link, which has a mode and a target.
            RenderedFile link = new RenderedFile("CLAUDE.md", FileMode.SYMLINK, "AGENTS.md", null, "link-sha", null,
                    null, EntityKind.AGENTS_FILE, UUID.randomUUID());

            // Act: the file is kept for a delivery.
            DeliveredFile deliveredFile = mapper.toDeliveredFile(link);

            // Assert: every field carries its value.
            assertThat(deliveredFile.sha256()).isEqualTo("link-sha");
            assertThat(deliveredFile.mode()).isEqualTo(FileMode.SYMLINK);
            assertThat(deliveredFile.symlinkTarget()).isEqualTo("AGENTS.md");
        }
    }

    @Nested
    @DisplayName("Answering a draft file save")
    class ToSaveResponse {

        @Test
        @DisplayName("Every field of the saved file reaches the answer, and an executable file is marked executable")
        void executableFile_mapsEveryField() {
            // Arrange: an executable file with content, an override and its entity.
            RenderedFile file = anExecutableFile();

            // Act: the save is answered.
            DraftFileSaveResponse saveAnswer = mapper.toSaveResponse(file);

            // Assert: every field carries its value.
            assertThat(saveAnswer.path()).isEqualTo(".agents/hooks/check.sh");
            assertThat(saveAnswer.kind()).isEqualTo(EntityKind.HOOK);
            assertThat(saveAnswer.entityId()).isEqualTo(file.entityId());
            assertThat(saveAnswer.sha256()).isEqualTo("file-sha");
            assertThat(saveAnswer.sizeBytes()).isEqualTo(RULE_CONTENT.length);
            assertThat(saveAnswer.executable()).isTrue();
            assertThat(saveAnswer.overridesPath()).isEqualTo(".agents/hooks/base.sh");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = FileMode.class, names = {"FILE", "SYMLINK"})
        @DisplayName("A plain file or a link is not executable")
        void plainFileOrLink_isNotExecutable(FileMode mode) {
            // Arrange: a file that is not executable.
            RenderedFile file = aFile("rule.md", mode);

            // Act: the save is answered.
            DraftFileSaveResponse saveAnswer = mapper.toSaveResponse(file);

            // Assert: the file is not marked executable.
            assertThat(saveAnswer.executable()).isFalse();
        }

        @Test
        @DisplayName("A saved link has no size")
        void link_hasNoSize() {
            // Arrange: a link without content.
            RenderedFile link = aLink();

            // Act: the save is answered.
            DraftFileSaveResponse saveAnswer = mapper.toSaveResponse(link);

            // Assert: the size is empty.
            assertThat(saveAnswer.sizeBytes()).isNull();
        }
    }

    @Nested
    @DisplayName("Opening one file of a version with its content")
    class ToFileContentResponse {

        @Test
        @DisplayName("Every field of the file, the version and the encoded content reach the response")
        void file_mapsEveryFieldWithTheContent() {
            // Arrange: a version and an executable file with content and an override.
            UUID versionId = UUID.randomUUID();
            RenderedFile file = anExecutableFile();

            // Act: the file is opened with its text.
            VersionFileContentResponse fileContent = mapper.toFileContentResponse(versionId, file, FileEncoding.UTF_8,
                    "Every answer is short.\n");

            // Assert: every field carries its value.
            assertThat(fileContent.versionId()).isEqualTo(versionId);
            assertThat(fileContent.path()).isEqualTo(".agents/hooks/check.sh");
            assertThat(fileContent.mode()).isEqualTo(FileMode.EXECUTABLE);
            assertThat(fileContent.sha256()).isEqualTo("file-sha");
            assertThat(fileContent.size()).isEqualTo(RULE_CONTENT.length);
            assertThat(fileContent.symlinkTarget()).isNull();
            assertThat(fileContent.encoding()).isEqualTo(FileEncoding.UTF_8);
            assertThat(fileContent.content()).isEqualTo("Every answer is short.\n");
            assertThat(fileContent.overridesPath()).isEqualTo(".agents/hooks/base.sh");
        }

        @Test
        @DisplayName("A link shows its target, with no size, encoding or content")
        void link_showsItsTargetWithoutContent() {
            // Arrange: a link without content.
            RenderedFile link = aLink();

            // Act: the link is opened.
            VersionFileContentResponse fileContent = mapper.toFileContentResponse(UUID.randomUUID(), link, null, null);

            // Assert: the target is shown and the size, encoding and content are empty.
            assertThat(fileContent.symlinkTarget()).isEqualTo("AGENTS.md");
            assertThat(fileContent.size()).isNull();
            assertThat(fileContent.encoding()).isNull();
            assertThat(fileContent.content()).isNull();
        }
    }

    @Nested
    @DisplayName("Showing how one file differs between two versions")
    class ToDiffResponse {

        @Test
        @DisplayName("A changed file shows its old and new mode, hash and link target, and the text diff")
        void modifiedFile_mapsBothSides() {
            // Arrange: a link that became an executable file.
            RenderedFile before = aLink();
            RenderedFile after = anExecutableFile();

            // Act: the difference is shown.
            FileDiffResponse fileDiff = mapper.toDiffResponse("CLAUDE.md", FileChange.MODIFIED, before, after, false,
                    "@@ -1 +1 @@");

            // Assert: every field carries its value.
            assertThat(fileDiff.path()).isEqualTo("CLAUDE.md");
            assertThat(fileDiff.change()).isEqualTo(FileChange.MODIFIED);
            assertThat(fileDiff.oldMode()).isEqualTo(FileMode.SYMLINK);
            assertThat(fileDiff.newMode()).isEqualTo(FileMode.EXECUTABLE);
            assertThat(fileDiff.oldSha256()).isNull();
            assertThat(fileDiff.newSha256()).isEqualTo("file-sha");
            assertThat(fileDiff.oldSymlinkTarget()).isEqualTo("AGENTS.md");
            assertThat(fileDiff.newSymlinkTarget()).isNull();
            assertThat(fileDiff.binary()).isFalse();
            assertThat(fileDiff.unifiedDiff()).isEqualTo("@@ -1 +1 @@");
        }

        @Test
        @DisplayName("An added file has no old mode, hash or link target")
        void addedFile_hasNoOldSide() {
            // Arrange: a file that only the newer version has.
            RenderedFile after = aLink();

            // Act: the difference is shown.
            FileDiffResponse fileDiff = mapper.toDiffResponse("CLAUDE.md", FileChange.ADDED, null, after, false, null);

            // Assert: the old side is empty.
            assertThat(fileDiff.oldMode()).isNull();
            assertThat(fileDiff.oldSha256()).isNull();
            assertThat(fileDiff.oldSymlinkTarget()).isNull();
        }

        @Test
        @DisplayName("A deleted file has no new mode, hash or link target")
        void deletedFile_hasNoNewSide() {
            // Arrange: a file that only the older version has.
            RenderedFile before = aLink();

            // Act: the difference is shown.
            FileDiffResponse fileDiff = mapper.toDiffResponse("CLAUDE.md", FileChange.DELETED, before, null, false, null);

            // Assert: the new side is empty.
            assertThat(fileDiff.newMode()).isNull();
            assertThat(fileDiff.newSha256()).isNull();
            assertThat(fileDiff.newSymlinkTarget()).isNull();
        }
    }

    @Nested
    @DisplayName("Describing a version in the history of a file")
    class ToHistoryEntry {

        @Test
        @DisplayName("Every field of the version, how it changed the file and whether it is current reach the entry")
        void version_mapsEveryField() {
            // Arrange: a version with every field set.
            Version version = aVersion();

            // Act: the version is described in the file's history.
            FileHistoryEntry historyEntry = mapper.toHistoryEntry(version, FileChange.MODIFIED, "file-sha", true);

            // Assert: every field carries its value.
            assertThat(historyEntry.versionId()).isEqualTo(version.getId());
            assertThat(historyEntry.number()).isEqualTo(7);
            assertThat(historyEntry.status()).isEqualTo(VersionStatus.APPROVED);
            assertThat(historyEntry.source()).isEqualTo(VersionSource.CLI);
            assertThat(historyEntry.change()).isEqualTo(FileChange.MODIFIED);
            assertThat(historyEntry.sha256()).isEqualTo("file-sha");
            assertThat(historyEntry.current()).isTrue();
            assertThat(historyEntry.proposedBy()).isEqualTo(version.getProposedBy());
            assertThat(historyEntry.reason()).isEqualTo("Shorter answers");
            assertThat(historyEntry.submittedAt()).isEqualTo(Instant.parse("2026-12-18T09:00:00Z"));
            assertThat(historyEntry.decidedAt()).isEqualTo(Instant.parse("2026-12-18T10:00:00Z"));
        }
    }

    @Nested
    @DisplayName("Describing a file a rebase cannot merge")
    class ToConflict {

        @Test
        @DisplayName("The path and how the draft and the current version each changed it reach the conflict")
        void conflict_mapsEveryField() {
            // Act: a file the draft modified and the current version deleted is described.
            RebaseConflict conflict = mapper.toConflict("rule.md", FileChange.MODIFIED, FileChange.DELETED);

            // Assert: every field carries its value.
            assertThat(conflict.path()).isEqualTo("rule.md");
            assertThat(conflict.draftChange()).isEqualTo(FileChange.MODIFIED);
            assertThat(conflict.currentChange()).isEqualTo(FileChange.DELETED);
        }
    }
}
