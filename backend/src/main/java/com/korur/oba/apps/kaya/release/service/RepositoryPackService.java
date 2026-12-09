package com.korur.oba.apps.kaya.release.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.release.dto.internal.PackMountInternal;
import com.korur.oba.apps.kaya.release.dto.request.PackParentRequest;
import com.korur.oba.apps.kaya.release.dto.request.PackRequiredRequest;
import com.korur.oba.apps.kaya.release.dto.request.RepositoryPackUpdateRequest;
import com.korur.oba.apps.kaya.release.dto.response.PackParentResponse;
import com.korur.oba.apps.kaya.release.dto.response.PackRequiredResponse;
import com.korur.oba.apps.kaya.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.kaya.release.dto.response.RepositoryPackResponse;
import com.korur.oba.apps.kaya.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Changes the packs a repository composes: its own pack order, the required packs every
 * repository of the organization composes, and the parent chain a pack brings in. A changed
 * composition is released at once. It also connects a new repository together with its first
 * release, so a connected repository is never without one.
 *
 * It writes the {@link com.korur.oba.apps.kaya.release.entity.RepositoryPack} rows of a repository,
 * sets the required flag through {@link com.korur.oba.apps.kaya.pack.service.PackService},
 * checks each pack with {@link com.korur.oba.apps.kaya.pack.service.PackQueryService} and the
 * repository with {@link com.korur.oba.apps.kaya.repository.service.RepositoryQueryService}, inserts
 * a new repository through {@link com.korur.oba.apps.kaya.repository.service.RepositoryService}, and
 * releases the new order through {@link ReleaseService}.
 *
 * Called by {@link com.korur.oba.apps.kaya.release.controller.RepositoryPackController},
 * {@link com.korur.oba.apps.kaya.repository.controller.RepositoryController},
 * {@link com.korur.oba.apps.kaya.release.controller.PackRequiredController} and
 * {@link com.korur.oba.apps.kaya.seed.service.SeedService}, which stores the pack list a root project
 * names.
 */
public interface RepositoryPackService {

    /**
     * Replaces the packs of a repository with the given ones, in that order, each at the root or
     * mounted in a folder. An unchanged list changes nothing and releases nothing. Otherwise the composition it leads to is validated, the
     * rows are replaced and the repository is released.
     *
     * @param actor          the user making the change, OWNER of the organization
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository
     * @param request        the packs in position order with their mount folders
     * @return the packs and the latest release
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such repository or pack, or deleted the pack
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_CFG_001 when a
     *         pack is listed twice or the composition breaks a rule, KAY_CFG_026 when a mount folder
     *         is malformed, below a delivered config folder, given twice, or inside or around another
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_003 when the
     *         composition gives a path from two packs not on one chain
     */
    RepositoryPackResponse replacePacks(User actor, UUID organizationId, UUID repositoryId, RepositoryPackUpdateRequest request);

    /**
     * Writes the packs of a repository for a seed, which validates and releases the compositions it
     * reaches itself: the rows are replaced when the list differs, under the locks
     * {@link #replacePacks} takes, and the folders are checked as {@link #replacePacks} checks
     * them; no composition is validated or released here.
     *
     * @param organizationId the organization of the repository
     * @param repositoryId   the repository
     * @param mounts         the packs in position order, each at the root or in its mount folder
     * @return true when the list changed
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such pack
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_CFG_001 when a
     *         pack is listed twice, KAY_CFG_026 when a mount folder is malformed, below a delivered
     *         config folder, given twice, or inside or around another
     */
    boolean writePacks(UUID organizationId, UUID repositoryId, List<PackMountInternal> mounts);

    /**
     * Moves a pack under another parent, or to the root, so the pack and every pack below it take the
     * new parent's chain. Every repository that composes the pack or a pack below it is composed
     * before and after the move; each whose composition changes is validated the way a pack list
     * change is and then released, all in one transaction. The pack and its descendants are also
     * checked against the new chain: each override their current versions record needs an item in
     * it, and none of their items may be one the new chain locks. The same parent as now changes
     * nothing and releases nothing.
     *
     * @param actor          the user making the change, OWNER of the organization
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param request        the new parent; null for a root pack
     * @return the parent and the number of releases created
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such pack or parent, or deleted it
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_037 when the
     *         parent is the pack itself or a pack below it; KAY_CFG_003 when a changed composition
     *         gives a path from two owners
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_CFG_031 when the
     *         new chain locks an item of the pack or a pack below it; KAY_CFG_001 when an override
     *         has no item in the new chain or a changed composition breaks another rule
     */
    PackParentResponse setPackParent(User actor, UUID organizationId, UUID packId, PackParentRequest request);

    /**
     * Sets whether every repository of the organization composes a pack, ahead of its own packs.
     * Every active repository is composed before and after the change; each whose composition
     * changes is validated and then released, all in one transaction. An unchanged flag changes
     * nothing and releases nothing; a pack without an approved version changes no composition.
     *
     * @param actor          the user making the change, OWNER of the organization
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param request        the new flag
     * @return the flag and the number of releases created
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such pack, or deleted it
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_CFG_001 when a
     *         changed composition breaks a rule, such as a guardrail without a settings file
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_003 when a
     *         changed composition gives a path from two owners
     */
    PackRequiredResponse setPackRequired(User actor, UUID organizationId, UUID packId, PackRequiredRequest request);

    /**
     * Connects a new repository to the organization by its git remote, stores the packs the owner
     * chose for it as its own pack list, and builds its first release from the organization's
     * required packs plus the chosen ones, in one transaction. The required and chosen packs are
     * locked first, in id order, so an approval of one of them sees the repository either before or
     * after, never half. An unknown, deleted or repeated chosen pack is refused before the approved
     * check. When no composed pack, nor any ancestor of one, has an approved version, the request is
     * refused before anything is written: a delivered checkout without a release would refuse every
     * tool but the read-only ones. A bad folder or a composition that breaks a rule rolls the
     * repository back too.
     *
     * @param actor          the signed-in user, OWNER of the organization
     * @param organizationId the organization of the request
     * @param request        the remote, the optional display name and the optional chosen packs
     * @return the connected repository and its first release, never null
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException GEN_API_001 with
     *         remoteUrl when Kaya does not accept the remote
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 with packId
     *         when a chosen pack is not one of the organization's packs, or is deleted
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_038 when no
     *         composed pack or ancestor of one has an approved version; KAY_VAL_019 with repositoryId
     *         and status when the organization already has a repository with this remote, ACTIVE or
     *         ARCHIVED; KAY_CFG_003 when the composition gives a path from two packs not on one chain
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException KAY_CFG_001 when a
     *         chosen pack is listed twice or the composition breaks a rule; KAY_CFG_026 with rootPath
     *         when a chosen folder is malformed, reserved, taken or overlaps another
     */
    RepositoryCreateResponse createRepository(User actor, UUID organizationId, RepositoryCreateRequest request);
}
