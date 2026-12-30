package com.korur.oba.apps.skills.version.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.skills.render.enums.FileEncoding;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.version.dto.embedded.DeliveredFile;
import com.korur.oba.apps.skills.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.skills.version.dto.embedded.RebaseConflict;
import com.korur.oba.apps.skills.version.dto.response.DraftFileSaveResponse;
import com.korur.oba.apps.skills.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionDetailResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionFileContentResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionFileResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.FileChange;

/**
 * Purpose:
 * Builds the responses of a {@link Version} and of the {@link RenderedFile}s it renders.
 *
 * Bigger picture:
 * The proposers' names are read here, through {@link SkillsUserQueryService}, in one lookup per
 * list. The base version numbers are passed in: they come from the version repository, which a
 * mapper does not read, and {@link com.korur.oba.apps.skills.version.service.VersionQueryService},
 * which reads them, builds its responses with this mapper, so the mapper cannot call it back. The
 * rendered files, their encoded content and their text diff are passed in too, because the render
 * domain produces them and the calling service chooses how the bytes are sent. Called only inside
 * a transaction of the version services.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class VersionMapper {

    private final SkillsUserQueryService skillsUserQueryService;

    /**
     * Purpose:
     * Maps versions with the names and numbers their pages show, in the given order. The approver
     * stays empty: the review domain adds it from the version's reviews.
     *
     * Bigger picture:
     * The proposers are named in one lookup for the whole list, however many versions it holds, in
     * the organization the versions store: every version of one call belongs to the same
     * organization, because each list is read within one. A person who left the platform keeps their
     * name. The base numbers come from the caller's one query of the base versions, because the
     * mapper reads no repository and
     * {@link com.korur.oba.apps.skills.version.service.VersionQueryService}, which reads them, builds its
     * responses with this mapper. A first version has no base and so no number.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions           the versions, all of one organization, in the order to keep; may be empty
     * @param baseVersionNumbers the number of each base version, by base version id
     * @return one response per version, in the same order, without its files
     */
    public List<VersionResponse> toResponses(List<Version> versions, Map<UUID, Integer> baseVersionNumbers) {
        // Every person who proposed one of the versions, each once
        Set<UUID> proposers = selectProposers(versions);

        // Their display names in one lookup, in the versions' organization; a person who left keeps theirs
        Map<UUID, String> proposerNames = findProposerNames(versions, proposers);

        // One response per version, in the given order, with its proposer's name and its base number
        return buildResponses(versions, proposerNames, baseVersionNumbers);
    }

    /**
     * Purpose:
     * Maps a version with its rendered file list.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getVersion} when one
     * version is opened; the file list comes from {@link #toFileResponses}, so the version and its files
     * are mapped in one place.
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
     * Bigger picture:
     * The row step of {@link #toFileResponses}. The content stays out because a file list can be long;
     * one file's content is read through {@link #toFileContentResponse}.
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
     * Bigger picture:
     * Feeds {@link #toDetailResponse}, one row per file through {@link #toFileResponse}.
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
     * Bigger picture:
     * {@link com.korur.oba.apps.skills.version.service.VersionService#propose} compares what a release
     * delivered, what is proposed and what is current by these three fields to find a stale proposal; the
     * hash stands in for the content.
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
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.version.service.VersionService#saveFile} after it stores
     * the file, so the editor gets the stored state back.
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
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getFileContent}, which
     * sends readable text as UTF-8 and anything else as base64, and leaves both empty for a file without
     * content.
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
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getDiff} for each path
     * that differs between the two versions.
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
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.version.service.VersionQueryService#getFileHistory} for
     * each version that changed the file;
     * {@link com.korur.oba.apps.skills.review.service.ReviewQueryService#getFileHistory} then adds the
     * reviews of each version.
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
     * Bigger picture:
     * Used by {@link com.korur.oba.apps.skills.version.service.VersionService#rebase} and by
     * {@link com.korur.oba.apps.skills.version.service.VersionService#propose} for a stale proposal, so
     * both answer a conflict in the same shape.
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

    /**
     * Purpose:
     * Selects the proposer of every version, each person once, in the order first seen.
     *
     * Bigger picture:
     * The first step of {@link #toResponses}: the people it picks are named by {@link #findProposerNames}
     * in one lookup.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions the versions
     * @return the proposers
     */
    private Set<UUID> selectProposers(List<Version> versions) {
        Set<UUID> proposers = new LinkedHashSet<>();
        // Every version has exactly one proposer.
        for (Version version : versions) {
            proposers.add(version.getProposedBy());
        }
        return proposers;
    }

    /**
     * Purpose:
     * Reads the display names of the proposers in the organization the versions belong to, deleted
     * users included, so a version keeps naming the person who proposed it.
     *
     * Bigger picture:
     * Lets {@link #toResponses} take the organization from the rows it maps instead of a separate
     * argument; an empty list has no row to take it from, and no proposer to name.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions  the versions, all of one organization
     * @param proposers their proposers, each once
     * @return the display name per proposer; empty for an empty list
     */
    private Map<UUID, String> findProposerNames(List<Version> versions, Set<UUID> proposers) {
        // An empty list has no proposers and no organization to name them in.
        if (versions.isEmpty()) {
            return Map.of();
        }
        // Every version of one call belongs to the same organization, so the first one names it.
        return skillsUserQueryService.getDisplayNamesIncludingDeleted(versions.getFirst().getOrganizationId(), proposers);
    }

    /**
     * Purpose:
     * Builds one response per version, in the given order, with the name and number already read
     * for it.
     *
     * Bigger picture:
     * The last step of {@link #toResponses}, which reads the names first, so building the responses reads
     * nothing.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions           the versions
     * @param proposerNames      the display name per proposer
     * @param baseVersionNumbers the number per base version id
     * @return one response per version
     */
    private List<VersionResponse> buildResponses(List<Version> versions, Map<UUID, String> proposerNames,
                                                 Map<UUID, Integer> baseVersionNumbers) {
        List<VersionResponse> responses = new ArrayList<>();
        // Describe every version, in the order given.
        for (Version version : versions) {
            UUID baseVersionId = null;
            Integer baseVersionNumber = null;
            // An owner's first version rests on no base; reading the id of a lazy base loads nothing.
            if (version.getBaseVersion() != null) {
                baseVersionId = version.getBaseVersion().getId();
                baseVersionNumber = baseVersionNumbers.get(baseVersionId);
            }
            responses.add(VersionResponse.builder()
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
                    .proposedByName(proposerNames.get(version.getProposedBy()))
                    .baseVersionNumber(baseVersionNumber)
                    .build());
        }
        return responses;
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
