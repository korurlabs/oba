package com.korur.oba.apps.skills.release.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.release.dto.internal.CompositionInternal;
import com.korur.oba.apps.skills.release.dto.request.ReleaseQueryRequest;
import com.korur.oba.apps.skills.release.dto.response.EffectiveItemResponse;
import com.korur.oba.apps.skills.release.dto.response.ReleaseDetailResponse;
import com.korur.oba.apps.skills.release.dto.response.ReleaseResponse;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * Reads releases and previews compositions. Other domains (session for a reported release, delivery for the signed
 * document) use it, never the release table. Every method checks the repository belongs to the
 * organization first, so a repository of another organization answers the same 404 as an unknown one.
 *
 * It reads {@link Release} and {@link com.korur.oba.apps.skills.release.entity.RepositoryPack} rows
 * and composes previews from the current {@link Version}s, through
 * {@link com.korur.oba.apps.skills.repository.service.RepositoryQueryService} and
 * {@link com.korur.oba.apps.skills.validation.service.ValidationQueryService}.
 *
 * Called by {@link com.korur.oba.apps.skills.release.controller.ReleaseController}, {@link ReleaseService},
 * {@link com.korur.oba.apps.skills.review.service.ReviewService},
 * {@link com.korur.oba.apps.skills.review.service.ReviewQueryService},
 * {@link com.korur.oba.apps.skills.link.service.LinkQueryService},
 * {@link com.korur.oba.apps.skills.seed.service.SeedService},
 * {@link com.korur.oba.apps.skills.session.service.SessionQueryService},
 * {@link com.korur.oba.apps.skills.session.service.SessionIngestService},
 * {@link com.korur.oba.apps.skills.delivery.service.DeliveryQueryService},
 * {@link com.korur.oba.apps.skills.delivery.service.DeliveryProposalService}, and by
 * {@link com.korur.oba.apps.skills.version.service.VersionService} for the lock and mount rule checks
 * of a saved draft file.
 */
public interface ReleaseQueryService {

    /**
     * Lists a repository's releases, newest number first.
     *
     * @param organizationId the organization of the request
     * @param repositoryId   the repository
     * @param request        page and amount
     * @return a page of releases
     */
    Page<ReleaseResponse> getReleases(UUID organizationId, UUID repositoryId, ReleaseQueryRequest request);

    /**
     * Purpose:
     * Builds the responses of releases with what their cause versions record: the pack and its name, the
     * version number, and the proposer with their display name. The versions, the packs and the names are
     * each read once for all the releases, never once per release.
     *
     * Bigger picture:
     * Used by the releases page and by the review command service, whose answer to an approval lists the
     * releases it caused. The work itself is done by
     * {@link com.korur.oba.apps.skills.release.mapper.ReleaseMapper#toResponses}; this method is how
     * another domain reaches it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the releases
     * @param releases       the releases, already loaded within the organization; may be empty
     * @return one response per release, in the order given
     */
    List<ReleaseResponse> getReleaseResponses(UUID organizationId, List<Release> releases);

    /**
     * Reads one release with its signature and delivered paths.
     *
     * @param organizationId the organization of the request
     * @param repositoryId   the repository
     * @param number         the release number
     * @return the release
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         repository has no release with that number
     */
    ReleaseDetailResponse getRelease(UUID organizationId, UUID repositoryId, int number);

    /**
     * Finds the newest release of a repository.
     *
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository
     * @return the release, or empty when the repository has none
     */
    Optional<Release> findLatest(UUID organizationId, UUID repositoryId);

    /**
     * Loads a release by number.
     *
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository
     * @param number         the release number
     * @return the release
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         repository has no release with that number
     */
    Release getEntityByNumber(UUID organizationId, UUID repositoryId, int number);

    /**
     * Finds a release by number, for a number a client reported.
     *
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository
     * @param number         the release number
     * @return the release, or empty when the repository has no release with that number
     */
    Optional<Release> findByNumber(UUID organizationId, UUID repositoryId, int number);

    /**
     * Loads a release by id. A release of another organization's repository answers the same 404
     * as an unknown id.
     *
     * @param organizationId the organization of the request
     * @param releaseId      the release
     * @return the release
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when no
     *         release of the organization has that id
     */
    Release getEntityById(UUID organizationId, UUID releaseId);

    /**
     * Whether a release of one of the organization's repositories delivers content with this hash,
     * so that delivery serves only content that went through a release and never that of a draft.
     *
     * @param organizationId the organization of the request
     * @param sha256         the content hash
     * @return true when at least one release of the organization names it
     */
    boolean isDelivered(UUID organizationId, String sha256);

    /**
     * Rebuilds the signed text of a release, which its signature covers, for delivery.
     *
     * @param organizationId the organization of the release
     * @param release        the release
     * @return the canonical document; it no longer verifies when the repository's remote URL changed
     *         after the release, which the CLI then refuses as a release of another repository
     */
    String toCanonicalJson(UUID organizationId, Release release);

    /**
     * Composes a repository as it would be released with some owners at another version, for a
     * review that checks a version in review, a seed that checks its import, and the links of a
     * draft. Each pack not replaced is composed at its current version.
     *
     * @param organizationId    the organization of the repository
     * @param repositoryId      the repository
     * @param versionIdsByOwner version ids by pack id, composed instead of the current
     *                          ones; empty for what the repository delivers now
     * @return the composition with its contents
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such repository or version
     */
    CompositionInternal previewComposition(UUID organizationId, UUID repositoryId, Map<UUID, UUID> versionIdsByOwner);

    /**
     * The repositories that compose a version's pack, at the root or as an ancestor of a pack they
     * list: each repository that lists the pack or one of its descendants, in id order, or each
     * active repository of the organization when the pack or one of its descendants is required,
     * since a required pack's chain is composed everywhere. An approval of a parent therefore
     * releases every repository its children reach, and no descendant gets a version of its own.
     *
     * @param organizationId the organization of the version
     * @param version        the version
     * @return the repository ids
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     */
    List<UUID> getComposingRepositoryIds(UUID organizationId, Version version);

    /**
     * The repositories that compose a pack, at the root or as an ancestor of a pack they list, as
     * {@link #getComposingRepositoryIds(UUID, Version)} finds them for a version of the pack.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @return the repository ids, in the order their release locks are taken
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     */
    List<UUID> getComposingRepositoryIds(UUID organizationId, UUID packId);

    /**
     * Purpose:
     * Counts, for several packs at once, the repositories that compose each pack as
     * {@link #getComposingRepositoryIds(UUID, UUID)} finds them, for a page that shows how far each
     * change reaches. The packs, the repository pack rows and, when a pack reaches a required one, the
     * active repositories are each read once for all the packs, so the cost does not grow with the number
     * of packs.
     *
     * Bigger picture:
     * {@link com.korur.oba.apps.skills.review.mapper.ReviewMapper} calls it once for a page of changes and
     * once for an opened change, so the list and the detail show the same number.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the packs
     * @param packIds        the packs; an id the organization does not have is left out
     * @return the number of composing repositories per pack id found
     */
    Map<UUID, Integer> countComposingRepositories(UUID organizationId, Collection<UUID> packIds);

    /**
     * Checks a pack and its descendants against their ancestor chains as they stand, as a move to
     * another parent must leave them: each override recorded in a current version whose item no
     * ancestor gives (OVERRIDE_BASE_MISSING), and each item a current version gives that an
     * ancestor locks (OVERRIDE_LOCKED, see {@link #getLockViolations}).
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @return the violations, without a repository, the pack first and then its descendants in
     *         {@link com.korur.oba.apps.skills.pack.service.PackQueryService#getDescendantIds} order;
     *         empty when every override still has its item and no item is locked
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     */
    List<Violation> getChainViolations(UUID organizationId, UUID packId);

    /**
     * The active repositories of an organization, which every required pack reaches. An archived
     * repository takes no new release from a required pack.
     *
     * @param organizationId the organization
     * @return the repository ids, in id order
     */
    List<UUID> getActiveRepositoryIds(UUID organizationId);

    /**
     * Checks every composition a version would change: each composing repository with the version
     * in place of its owner's current one. The version's items are also checked against the locks of its pack's ancestors, see {@link #getLockViolations}, even
     * when no repository composes the pack.
     *
     * @param organizationId the organization of the version
     * @param version        the version, usually in review
     * @return the violations, empty when every composition is valid
     */
    List<Violation> validateVersion(UUID organizationId, Version version);

    /**
     * The items a pack would replace though an ancestor locks them: an item, a file or a whole
     * skill directory, that an ancestor's current version gives while the ancestor is required or
     * the item is a guardrail. Checked whatever repositories compose the pack, so a pack no
     * repository uses yet cannot store such an item either.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack that stores the paths
     * @param paths          the stored paths to check
     * @return one OVERRIDE_LOCKED violation per locked item and locking ancestor, without a repository
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     */
    List<Violation> getLockViolations(UUID organizationId, UUID packId, Collection<String> paths);

    /**
     * Checks a file a pack stores against every folder the pack is mounted at, in any repository
     * of the organization: a rule in its namespace needs paths whose every pattern lies under each
     * of those folders. Read only; the stored bytes are never rewritten.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param path           the stored path
     * @param mode           the file mode
     * @param content        the file bytes; null for a symlink
     * @return one MOUNT_RULE_SCOPE violation per folder the rule is not scoped to, without a repository
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     */
    List<Violation> getRuleScopeViolations(UUID organizationId, UUID packId, String path, FileMode mode, byte[] content);

    /**
     * The overrides a pack would lock if it were required: each item a descendant's current version
     * gives that the pack's current version gives too, whether or not an override was recorded for it,
     * since a required pack locks its items for every level below it.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @return one OVERRIDE_LOCKED violation per overriding descendant and item, descendants in
     *         {@link com.korur.oba.apps.skills.pack.service.PackQueryService#getDescendantIds} order and items by
     *         path, naming the pack first
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     */
    List<Violation> getLockedOverrides(UUID organizationId, UUID packId);

    /**
     * A pack's effective config: the items a version of the pack stores, each with the override it
     * makes of an ancestor's item, and on request the items its ancestors' current versions give
     * that it does not store, each from the nearest ancestor that gives it. An own item is an
     * override when an ancestor delivers it or the version records one; its status compares the
     * nearest ancestor's current item with the item at the recorded base.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param versionId      a version or draft of the pack; null for its current version
     * @param inherited      true to add the inherited items
     * @return the items sorted by path
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack, or the version is not one of the pack's
     */
    List<EffectiveItemResponse> getEffective(UUID organizationId, UUID packId, UUID versionId, boolean inherited);
}
