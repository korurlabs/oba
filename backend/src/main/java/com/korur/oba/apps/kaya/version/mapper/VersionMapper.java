package com.korur.oba.apps.kaya.version.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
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

/**
 * Purpose:
 * Builds the responses of a {@link Version} and of the {@link RenderedFile}s it renders.
 *
 * Bigger picture:
 * The values a page reads for many versions at once, such as the proposer's name and the base
 * number, and the encoded content and text diff of a file, come from the calling service, which
 * decides how they are read and how bytes are sent. Nothing here reads the database.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class VersionMapper {

    /**
     * Purpose:
     * Maps a version with the names and numbers its pages show. The approver stays empty: the
     * review domain adds it from the version's reviews.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version           the version
     * @param proposedByName    the proposer's display name; null when the user no longer exists
     * @param baseVersionNumber the number of the base version; null for a first version
     * @return the version without its files
     */
    public VersionResponse toResponse(Version version, String proposedByName, Integer baseVersionNumber) {
        // The version this one was derived from; an owner's first version has none.
        UUID baseVersionId = selectBaseVersionId(version);

        return VersionResponse.builder()
                .id(version.getId())
                .packId(version.getPackId())
                .number(version.getNumber())
                .status(version.getStatus())
                .baseVersionId(baseVersionId)
                .proposedBy(version.getProposedBy())
                .source(version.getSource())
                .reason(version.getReason())
                .executableChange(version.getExecutableChange())
                .manifestSha256(version.getManifestSha256())
                .submittedAt(version.getSubmittedAt())
                .decidedAt(version.getDecidedAt())
                .createdAt(version.getCreatedAt())
                .updatedAt(version.getUpdatedAt())
                .proposedByName(proposedByName)
                .baseVersionNumber(baseVersionNumber)
                .build();
    }

    /**
     * Purpose:
     * Maps a version with its rendered file list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version the version
     * @param files   its files, as {@link #toFileResponses} maps them
     * @return the version with its files
     */
    public VersionDetailResponse toDetailResponse(Version version, List<VersionFileResponse> files) {
        // The version this one was derived from; an owner's first version has none.
        UUID baseVersionId = selectBaseVersionId(version);

        return VersionDetailResponse.builder()
                .id(version.getId())
                .packId(version.getPackId())
                .number(version.getNumber())
                .status(version.getStatus())
                .baseVersionId(baseVersionId)
                .proposedBy(version.getProposedBy())
                .source(version.getSource())
                .reason(version.getReason())
                .executableChange(version.getExecutableChange())
                .manifestSha256(version.getManifestSha256())
                .submittedAt(version.getSubmittedAt())
                .decidedAt(version.getDecidedAt())
                .createdAt(version.getCreatedAt())
                .updatedAt(version.getUpdatedAt())
                .files(files)
                .build();
    }

    /**
     * Purpose:
     * Maps one rendered file to its row in a version's file list, without its content.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param file the rendered file
     * @return the file row
     */
    public VersionFileResponse toFileResponse(RenderedFile file) {
        // The size in bytes; a link has no content and so no size.
        Integer size = countContentBytes(file.content());

        return VersionFileResponse.builder()
                .path(file.path())
                .sha256(file.sha256())
                .mode(file.mode())
                .size(size)
                .symlinkTarget(file.symlinkTarget())
                .overridesPath(file.overridesPath())
                .build();
    }

    /**
     * Purpose:
     * Maps the rendered files of a version to its file list, in the given order.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param files the rendered files
     * @return one row per file
     */
    public List<VersionFileResponse> toFileResponses(List<RenderedFile> files) {
        // One row per file, in the order the render gives them
        return buildFileResponses(files);
    }

    /**
     * Purpose:
     * Keeps what a delivery compares of a rendered file: its hash, mode and link target.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param file the rendered file
     * @return the delivered file
     */
    public DeliveredFile toDeliveredFile(RenderedFile file) {
        return new DeliveredFile(file.sha256(), file.mode(), file.symlinkTarget());
    }

    /**
     * Purpose:
     * Maps a file just saved into a draft to the answer of the save.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param file the file as the draft now renders it
     * @return the save answer
     */
    public DraftFileSaveResponse toSaveResponse(RenderedFile file) {
        // The size in bytes; a link has no content and so no size.
        Integer sizeBytes = countContentBytes(file.content());

        // Only a file with the executable mode runs; a plain file or a link does not.
        boolean executable = isExecutable(file.mode());

        return DraftFileSaveResponse.builder()
                .path(file.path())
                .kind(file.entityKind())
                .entityId(file.entityId())
                .sha256(file.sha256())
                .sizeBytes(sizeBytes)
                .executable(executable)
                .overridesPath(file.overridesPath())
                .build();
    }

    /**
     * Purpose:
     * Maps one file of a version with its content, encoded as the caller chose.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versionId the version the file belongs to
     * @param file      the rendered file
     * @param encoding  how the content is encoded; null for a link
     * @param content   the encoded content; null for a link
     * @return the file with its content
     */
    public VersionFileContentResponse toFileContentResponse(UUID versionId, RenderedFile file, FileEncoding encoding,
                                                            String content) {
        // The size in bytes; a link has no content and so no size.
        Integer size = countContentBytes(file.content());

        return VersionFileContentResponse.builder()
                .versionId(versionId)
                .path(file.path())
                .mode(file.mode())
                .sha256(file.sha256())
                .size(size)
                .symlinkTarget(file.symlinkTarget())
                .encoding(encoding)
                .content(content)
                .overridesPath(file.overridesPath())
                .build();
    }

    /**
     * Purpose:
     * Maps how one file differs between two versions.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param path        the file path
     * @param change      whether the file was added, modified or deleted
     * @param before      the file in the version compared against; null when it was added
     * @param after       the file in the version itself; null when it was deleted
     * @param binary      whether the content is not text, so no text diff is shown
     * @param unifiedDiff the text diff; null for a binary file
     * @return the file difference
     */
    public FileDiffResponse toDiffResponse(String path, FileChange change, RenderedFile before, RenderedFile after,
                                           boolean binary, String unifiedDiff) {
        // The file as it was; an added file had no earlier mode, hash or link target.
        FileMode oldMode = selectMode(before);
        String oldSha256 = selectSha256(before);
        String oldSymlinkTarget = selectSymlinkTarget(before);

        // The file as it is now; a deleted file has no mode, hash or link target left.
        FileMode newMode = selectMode(after);
        String newSha256 = selectSha256(after);
        String newSymlinkTarget = selectSymlinkTarget(after);

        return FileDiffResponse.builder()
                .path(path)
                .change(change)
                .oldMode(oldMode)
                .newMode(newMode)
                .oldSha256(oldSha256)
                .newSha256(newSha256)
                .oldSymlinkTarget(oldSymlinkTarget)
                .newSymlinkTarget(newSymlinkTarget)
                .binary(binary)
                .unifiedDiff(unifiedDiff)
                .build();
    }

    /**
     * Purpose:
     * Describes one version in the history of a file: how it changed the file and whether it is
     * the version in force.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version the version that changed the file
     * @param change  how it changed the file
     * @param sha256  the file's hash after the change; null when the version deleted it
     * @param current whether the version is the pack's current one
     * @return the history entry
     */
    public FileHistoryEntry toHistoryEntry(Version version, FileChange change, String sha256, boolean current) {
        return FileHistoryEntry.builder()
                .versionId(version.getId())
                .number(version.getNumber())
                .status(version.getStatus())
                .source(version.getSource())
                .change(change)
                .sha256(sha256)
                .current(current)
                .proposedBy(version.getProposedBy())
                .reason(version.getReason())
                .submittedAt(version.getSubmittedAt())
                .decidedAt(version.getDecidedAt())
                .build();
    }

    /**
     * Purpose:
     * Describes a file that a draft and the current version both changed, so a rebase cannot
     * merge it on its own.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param path          the file path
     * @param draftChange   how the draft changed the file
     * @param currentChange how the current version changed it
     * @return the conflict
     */
    public RebaseConflict toConflict(String path, FileChange draftChange, FileChange currentChange) {
        return new RebaseConflict(path, draftChange, currentChange);
    }

    private UUID selectBaseVersionId(Version version) {
        // An owner's first version rests on no base; reading the id of a lazy base loads nothing.
        if (version.getBaseVersion() == null) {
            return null;
        }
        return version.getBaseVersion().getId();
    }

    private List<VersionFileResponse> buildFileResponses(List<RenderedFile> files) {
        List<VersionFileResponse> rows = new ArrayList<>();
        // One row per rendered file, in the same order.
        for (RenderedFile file : files) {
            rows.add(toFileResponse(file));
        }
        return rows;
    }

    private Integer countContentBytes(byte[] content) {
        // A link stores its target, not content, so it has no size.
        if (content == null) {
            return null;
        }
        return content.length;
    }

    private boolean isExecutable(FileMode mode) {
        return mode == FileMode.EXECUTABLE;
    }

    private FileMode selectMode(RenderedFile file) {
        // A side of the comparison where the file does not exist has no mode.
        if (file == null) {
            return null;
        }
        return file.mode();
    }

    private String selectSha256(RenderedFile file) {
        // A side of the comparison where the file does not exist has no hash.
        if (file == null) {
            return null;
        }
        return file.sha256();
    }

    private String selectSymlinkTarget(RenderedFile file) {
        // A side of the comparison where the file does not exist has no link target.
        if (file == null) {
            return null;
        }
        return file.symlinkTarget();
    }
}
