package com.korur.oba.apps.skills.release.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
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
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.signing.dto.embedded.SignedManifest;
import com.korur.oba.apps.skills.signing.dto.embedded.SignedManifestFile;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.service.VersionQueryService;

/**
 * Purpose:
 * Builds the responses of a {@link Release} and of the pack flag changes that release, turns a
 * composition into the stored manifest entries, and turns stored entries into the signed document.
 *
 * Bigger picture:
 * The cause of a listed release (its version's pack, number and proposer) is read here, through
 * {@link VersionQueryService} and {@link PackQueryService}, and the proposer's name through
 * {@link SkillsUserQueryService}, each once per list; a person who left the platform keeps their name.
 * None of them depends on this mapper, so the lookups make no bean cycle. The signed document is
 * built from the stored entries in both directions, so a release signed at creation and the
 * document a delivery rebuilds later are the same bytes. The effective items, their overrides, the
 * composed pack entries and the release counts of a flag change are worked out by the release
 * services from the composition, which a mapper does not run, so they are passed in as values.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class ReleaseMapper {

    private final VersionQueryService versionQueryService;
    private final PackQueryService packQueryService;
    private final SkillsUserQueryService skillsUserQueryService;

    /**
     * Purpose:
     * Maps the releases of a list with what their cause versions record, in the given order.
     *
     * Bigger picture:
     * A release row holds only its cause version's id. The cause versions, the names of their packs
     * and the names of their proposers are each read once for the whole list, however many releases
     * it holds. A pack deleted since the release is still named, and so is a proposer who left. A release stores only its
     * repository, not its organization, so the caller names the one the versions and packs are read in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization the releases belong to; a release stores only its repository
     * @param releases       the releases, in the order to keep
     * @return one response per release, in the same order
     */
    public List<ReleaseResponse> toResponses(UUID organizationId, List<Release> releases) {
        // The cause version of every release, each once
        Set<UUID> causeVersionIds = selectCauseVersions(releases);

        // Those versions in one read, by id
        Map<UUID, Version> causeVersions = findCauseVersions(organizationId, causeVersionIds);

        // The pack of every cause version, each once
        Set<UUID> causePackIds = selectCausePacks(causeVersions.values());

        // The names of those packs in one read, deleted packs included
        Map<UUID, String> causePackNames = findPackNames(organizationId, causePackIds);

        // The person who proposed every cause version, each once
        Set<UUID> proposers = selectProposers(causeVersions.values());

        // Their display names in one lookup; a proposer who left keeps theirs
        Map<UUID, String> proposerNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                proposers);

        // One response per release, in the given order, with its cause
        return buildResponses(releases, causeVersions, causePackNames, proposerNames);
    }

    /**
     * Purpose:
     * Maps one release with its signature, its delivered paths and the pack versions it composed.
     *
     * Bigger picture:
     * Called when one release is opened; it shows everything the release stored, so it reads nothing else
     * and names no cause. The releases page uses {@link #toResponses} instead.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param release the release
     * @return the release detail
     */
    public ReleaseDetailResponse toDetailResponse(Release release) {
        // The number of delivered paths is the length of the stored manifest.
        int fileCount = release.getManifest().size();

        return ReleaseDetailResponse.builder()
                .id(release.getId())
                .repositoryId(release.getRepositoryId())
                .number(release.getNumber())
                .causeVersionId(release.getCauseVersionId())
                .manifestSha256(release.getManifestSha256())
                .signature(release.getSignature())
                .keyId(release.getKeyId())
                .fileCount(fileCount)
                .createdAt(release.getCreatedAt())
                .files(release.getManifest())
                .packVersions(release.getPackVersions())
                .build();
    }

    /**
     * Purpose:
     * Maps the packs a repository composes, with its latest release.
     *
     * Bigger picture:
     * The composed packs are worked out by
     * {@link com.korur.oba.apps.skills.release.service.RepositoryPackQueryService}, which builds this
     * response with this mapper, and the release comes from the release repository, so both are
     * passed in. The embedded release names no cause: only the release list and a review result do.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param repositoryId the repository
     * @param packs        the required packs, then the repository's own packs in display order
     * @param release      its latest release; null while nothing composed has an approved version
     * @return the repository's packs
     */
    public RepositoryPackResponse toPackResponse(UUID repositoryId, List<RepositoryPackEntryResponse> packs,
                                                 Release release) {
        // The latest release without its cause; none before the first release
        ReleaseResponse latestRelease = buildEmbeddedRelease(release);

        return RepositoryPackResponse.builder()
                .repositoryId(repositoryId)
                .packs(packs)
                .release(latestRelease)
                .build();
    }

    /**
     * Purpose:
     * Maps a newly connected repository with its first release.
     *
     * Bigger picture:
     * The repository is created by the repository domain and the release by the release service in
     * the same transaction, so both are passed in. The embedded release names no cause: only the
     * release list and a review result do.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param repository the connected repository
     * @param release    its first release; a connect without one is refused before this
     * @return the connect answer
     */
    public RepositoryCreateResponse toCreateResponse(RepositoryResponse repository, Release release) {
        // The first release, without its cause
        ReleaseResponse firstRelease = buildEmbeddedRelease(release);

        return RepositoryCreateResponse.builder()
                .repository(repository)
                .release(firstRelease)
                .build();
    }

    /**
     * Purpose:
     * Maps one pack a repository composes, with the folder it is mounted in.
     *
     * Bigger picture:
     * {@link com.korur.oba.apps.skills.release.service.RepositoryPackQueryService#getComposedPacks} works
     * out the composed packs, required packs first, and maps each with this method; the result goes into
     * {@link #toPackResponse}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param pack     the pack
     * @param rootPath the folder the repository mounts it in; null at the repository root
     * @return the composed pack entry
     */
    public RepositoryPackEntryResponse toPackEntry(Pack pack, String rootPath) {
        return RepositoryPackEntryResponse.builder()
                .id(pack.getId())
                .name(pack.getName())
                .parentPackId(pack.getParentPackId())
                .currentVersionId(pack.getCurrentVersionId())
                .required(pack.isRequired())
                .rootPath(rootPath)
                .createdAt(pack.getCreatedAt())
                .updatedAt(pack.getUpdatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps the answer to a change of a pack's required flag.
     *
     * Bigger picture:
     * The repository pack command service counts the releases the change caused and passes the count in;
     * an unchanged flag answers with 0 releases.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packId       the pack
     * @param required     its required flag after the change
     * @param releaseCount the releases created, one per active repository whose composition changed
     * @return the answer
     */
    public PackRequiredResponse toPackRequiredResponse(UUID packId, boolean required, int releaseCount) {
        return PackRequiredResponse.builder()
                .packId(packId)
                .required(required)
                .releaseCount(releaseCount)
                .build();
    }

    /**
     * Purpose:
     * Maps the answer to a change of a pack's parent.
     *
     * Bigger picture:
     * The repository pack command service counts the releases the new parent caused and passes the count
     * in; an unchanged parent answers with 0 releases.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packId       the pack
     * @param parentPackId its parent after the change; null for a root pack
     * @param releaseCount the releases the move created
     * @return the answer
     */
    public PackParentResponse toPackParentResponse(UUID packId, UUID parentPackId, int releaseCount) {
        return PackParentResponse.builder()
                .packId(packId)
                .parentPackId(parentPackId)
                .releaseCount(releaseCount)
                .build();
    }

    /**
     * Purpose:
     * Maps one item of a pack's effective config, as the composition works it out.
     *
     * Bigger picture:
     * {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService#getEffective} walks the pack and
     * its ancestors and maps every item it finds with this method, own items with their override.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param path            the item: a file path, or a skill directory ending in a slash
     * @param kind            what the item is stored as; null for a link no row stores
     * @param sourcePackId    the pack that gives the item
     * @param sourceVersionId the version of that pack that gives it
     * @param own             whether the pack stores the item itself
     * @param locked          why the pack may not override the item; null when it may
     * @param override        the override an own item makes; null for an inherited item
     * @return the effective item
     */
    public EffectiveItemResponse toEffectiveItem(String path, EntityKind kind, UUID sourcePackId, UUID sourceVersionId,
                                                 boolean own, ItemLock locked, EffectiveOverrideResponse override) {
        return EffectiveItemResponse.builder()
                .path(path)
                .kind(kind)
                .sourcePackId(sourcePackId)
                .sourceVersionId(sourceVersionId)
                .own(own)
                .locked(locked)
                .override(override)
                .build();
    }

    /**
     * Purpose:
     * Maps how an own item overrides the item an ancestor delivers.
     *
     * Bigger picture:
     * Built by the release query service while it works out the effective config, which reads the item
     * numbers and decides the status; the result goes into {@link #toEffectiveItem}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param basePackId        the ancestor pack the override is based on
     * @param baseVersionId     the ancestor version the override was reviewed against; null when none is known
     * @param baseItemVersion   the item's version number at the base version; null without a base
     * @param parentVersionId   the current version of the nearest ancestor delivering the item; null when none does
     * @param parentItemVersion the item's version number at the parent version; null when no ancestor delivers it
     * @param status            CURRENT, PARENT_UPDATED or PARENT_REMOVED
     * @return the override
     */
    public EffectiveOverrideResponse toEffectiveOverride(UUID basePackId, UUID baseVersionId, Integer baseItemVersion,
                                                         UUID parentVersionId, Integer parentItemVersion,
                                                         OverrideStatus status) {
        return EffectiveOverrideResponse.builder()
                .basePackId(basePackId)
                .baseVersionId(baseVersionId)
                .baseItemVersion(baseItemVersion)
                .parentVersionId(parentVersionId)
                .parentItemVersion(parentItemVersion)
                .status(status)
                .build();
    }

    /**
     * Purpose:
     * Turns the files of a composition into the entries a release stores, in the given order.
     *
     * Bigger picture:
     * The release command service stores these entries as the manifest of a new release and signs them
     * through {@link #toSignedManifest}, so what is stored and what is signed come from the same list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param files the composed files
     * @return one stored entry per file, in the same order
     */
    public List<ReleaseEntry> toEntries(List<ComposedFileInternal> files) {
        // One stored entry per composed file, in the composition's order
        return buildEntries(files);
    }

    /**
     * Purpose:
     * Builds the document a release signs from its stored entries.
     *
     * Bigger picture:
     * Built from the stored entries both when a release is signed and when a delivery rebuilds the
     * document later, so both are the same bytes and the stored signature still verifies.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organization the organization id, as text
     * @param remoteUrl    the repository's remote URL
     * @param number       the release number
     * @param createdAt    the release time, as signed text
     * @param files        the stored entries
     * @return the signed document
     */
    public SignedManifest toSignedManifest(String organization, String remoteUrl, int number, String createdAt,
                                           List<ReleaseEntry> files) {
        // The signed part of every stored entry, in the stored order
        List<SignedManifestFile> signedFiles = buildSignedFiles(files);

        return SignedManifest.builder()
                .organization(organization)
                .remoteUrl(remoteUrl)
                .number(number)
                .createdAt(createdAt)
                .files(signedFiles)
                .build();
    }

    /**
     * Purpose:
     * Picks the cause version of every release, each once, so they are read in one query.
     *
     * Bigger picture:
     * The first step of {@link #toResponses}: the ids it picks are read in one query by
     * {@link #findCauseVersions}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param releases the releases of the list
     * @return the cause version ids
     */
    private Set<UUID> selectCauseVersions(List<Release> releases) {
        Set<UUID> causeVersions = new LinkedHashSet<>();
        // Every release rests on exactly one cause version.
        for (Release release : releases) {
            causeVersions.add(release.getCauseVersionId());
        }
        return causeVersions;
    }

    /**
     * Purpose:
     * Reads the cause versions in one query and files them by id, so each release finds its cause.
     *
     * Bigger picture:
     * The second step of {@link #toResponses}. The versions come as entities from
     * {@link VersionQueryService#getEntitiesByIds}, the version domain's lookup for other domains, so
     * the mapper reads the pack, the number and the proposer from the rows themselves.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the versions
     * @param versionIds     the cause version ids
     * @return the cause version per version id; a version not found has no entry
     */
    private Map<UUID, Version> findCauseVersions(UUID organizationId, Set<UUID> versionIds) {
        Map<UUID, Version> causeVersions = new HashMap<>();
        // File every version found under its id.
        for (Version version : versionQueryService.getEntitiesByIds(organizationId, versionIds)) {
            causeVersions.put(version.getId(), version);
        }
        return causeVersions;
    }

    /**
     * Purpose:
     * Picks the pack of every cause version, each once, so they are read in one query.
     *
     * Bigger picture:
     * The third step of {@link #toResponses}: the packs it picks are named by {@link #findPackNames}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param causeVersions the cause versions of the list
     * @return the pack ids
     */
    private Set<UUID> selectCausePacks(Collection<Version> causeVersions) {
        Set<UUID> causePacks = new LinkedHashSet<>();
        // Every version belongs to exactly one pack.
        for (Version version : causeVersions) {
            causePacks.add(version.getPackId());
        }
        return causePacks;
    }

    /**
     * Purpose:
     * Picks the proposer of every cause version, each person once, so they are named in one lookup.
     *
     * Bigger picture:
     * The fifth step of {@link #toResponses}: the people it picks are named through
     * {@link SkillsUserQueryService#getDisplayNamesIncludingDeleted}, which keeps the name of a person
     * who left.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param causeVersions the cause versions of the list
     * @return the proposer ids
     */
    private Set<UUID> selectProposers(Collection<Version> causeVersions) {
        Set<UUID> proposers = new LinkedHashSet<>();
        // Every version has exactly one proposer.
        for (Version version : causeVersions) {
            proposers.add(version.getProposedBy());
        }
        return proposers;
    }

    /**
     * Purpose:
     * Reads the names of the given packs in one query, deleted packs included, so an old release
     * still names its pack.
     *
     * Bigger picture:
     * The fourth step of {@link #toResponses}; {@link #buildResponses} looks each cause pack's name up
     * here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the packs
     * @param packIds        the pack ids
     * @return the name per pack id
     */
    private Map<UUID, String> findPackNames(UUID organizationId, Set<UUID> packIds) {
        Map<UUID, String> packNames = new HashMap<>();
        // Note the name of every pack found, so each release finds its pack's name.
        for (Pack pack : packQueryService.getEntitiesByIds(organizationId, packIds)) {
            packNames.put(pack.getId(), pack.getName());
        }
        return packNames;
    }

    /**
     * Purpose:
     * Builds one response per release, in the given order, with the cause and its proposer's name
     * already read for it.
     *
     * Bigger picture:
     * The last step of {@link #toResponses}, which reads the cause versions, the pack names and the
     * proposer names first, so building a page reads nothing.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param releases       the releases
     * @param causeVersions  the cause versions per version id
     * @param causePackNames the pack names per pack id
     * @param proposerNames  the display names per proposer id
     * @return one response per release
     */
    private List<ReleaseResponse> buildResponses(List<Release> releases, Map<UUID, Version> causeVersions,
                                                 Map<UUID, String> causePackNames, Map<UUID, String> proposerNames) {
        List<ReleaseResponse> responses = new ArrayList<>();
        // Describe every release, in the order given.
        for (Release release : releases) {
            ReleaseResponse.ReleaseResponseBuilder response = ReleaseResponse.builder()
                    .id(release.getId())
                    .repositoryId(release.getRepositoryId())
                    .number(release.getNumber())
                    .causeVersionId(release.getCauseVersionId())
                    .manifestSha256(release.getManifestSha256())
                    .keyId(release.getKeyId())
                    .fileCount(release.getManifest().size())
                    .createdAt(release.getCreatedAt());
            Version cause = causeVersions.get(release.getCauseVersionId());
            // The cause version always exists, since a version is never deleted; the check keeps a
            // missing one from failing the whole list.
            if (cause != null) {
                response.causePackId(cause.getPackId())
                        .causePackName(causePackNames.get(cause.getPackId()))
                        .causeVersionNumber(cause.getNumber())
                        .causeVersionProposedBy(cause.getProposedBy())
                        .causeVersionProposedByName(proposerNames.get(cause.getProposedBy()));
            }
            responses.add(response.build());
        }
        return responses;
    }

    /**
     * Purpose:
     * Builds a release embedded in another response, without its cause.
     *
     * Bigger picture:
     * Shared by {@link #toPackResponse} and {@link #toCreateResponse}, whose screens show the release
     * itself and not what caused it, so they read no cause.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param release the release; null when there is none
     * @return the release response; null when there is no release
     */
    private ReleaseResponse buildEmbeddedRelease(Release release) {
        // A repository whose composed packs have no approved version yet has no release.
        if (release == null) {
            return null;
        }
        return ReleaseResponse.builder()
                .id(release.getId())
                .repositoryId(release.getRepositoryId())
                .number(release.getNumber())
                .causeVersionId(release.getCauseVersionId())
                .manifestSha256(release.getManifestSha256())
                .keyId(release.getKeyId())
                .fileCount(release.getManifest().size())
                .createdAt(release.getCreatedAt())
                .build();
    }

    /**
     * Purpose:
     * Builds the stored entry of every composed file, in the given order.
     *
     * Bigger picture:
     * The step behind {@link #toEntries}; its loop stays out of the public method.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param files the composed files
     * @return one entry per file
     */
    private List<ReleaseEntry> buildEntries(List<ComposedFileInternal> files) {
        List<ReleaseEntry> entries = new ArrayList<>();
        // Store every composed file, in the same order. A new entry carries no deny: the guardrails
        // are rendered into .claude/settings.json and the Codex files. The field stays on the entry
        // for releases stored before, whose CLI still merges it.
        for (ComposedFileInternal file : files) {
            entries.add(ReleaseEntry.builder()
                    .path(file.path())
                    .sha256(file.sha256())
                    .mode(file.mode())
                    .target(file.symlinkTarget())
                    .size(file.size())
                    .alwaysOn(file.alwaysOn())
                    .ownerId(file.ownerId())
                    .versionId(file.versionId())
                    .overridesPath(file.overridesPath())
                    .narrowedBy(file.narrowedBy())
                    .build());
        }
        return entries;
    }

    /**
     * Purpose:
     * Builds the signed part of every stored entry, in the given order.
     *
     * Bigger picture:
     * The step behind {@link #toSignedManifest}; its loop stays out of the public method.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param entries the stored entries
     * @return one signed file per entry
     */
    private List<SignedManifestFile> buildSignedFiles(List<ReleaseEntry> entries) {
        List<SignedManifestFile> signedFiles = new ArrayList<>();
        // Sign every stored entry, in the stored order.
        for (ReleaseEntry entry : entries) {
            String mode = null;
            // The mode is signed by its name; an entry stored without one is signed without one, so
            // its document keeps the bytes it was first signed with.
            if (entry.mode() != null) {
                mode = entry.mode().name();
            }
            signedFiles.add(SignedManifestFile.builder()
                    .path(entry.path())
                    .sha256(entry.sha256())
                    .mode(mode)
                    .target(entry.target())
                    .alwaysOn(entry.alwaysOn())
                    .deny(entry.deny())
                    .build());
        }
        return signedFiles;
    }
}
