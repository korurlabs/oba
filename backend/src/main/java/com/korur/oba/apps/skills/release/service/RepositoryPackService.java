package com.korur.oba.apps.skills.release.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.release.dto.internal.PackMountInternal;
import com.korur.oba.apps.skills.release.dto.request.PackParentRequest;
import com.korur.oba.apps.skills.release.dto.request.PackRequiredRequest;
import com.korur.oba.apps.skills.release.dto.request.RepositoryPackUpdateRequest;
import com.korur.oba.apps.skills.release.dto.response.PackParentResponse;
import com.korur.oba.apps.skills.release.dto.response.PackRequiredResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryPackResponse;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Changes the packs a repository composes: its own pack order, the required packs every
 * repository of the organization composes, and the parent chain a pack brings in. A changed
 * composition is released at once. It also connects a new repository together with its first
 * release, so a connected repository is never without one.
 *
 * It writes the {@link com.korur.oba.apps.skills.release.entity.RepositoryPack} rows of a repository,
 * sets the required flag through {@link com.korur.oba.apps.skills.pack.service.PackService},
 * checks each pack with {@link com.korur.oba.apps.skills.pack.service.PackQueryService} and the
 * repository with {@link com.korur.oba.apps.skills.repository.service.RepositoryQueryService}, inserts
 * a new repository through {@link com.korur.oba.apps.skills.repository.service.RepositoryService}, and
 * releases the new order through {@link ReleaseService}.
 *
 * Called by {@link com.korur.oba.apps.skills.release.controller.RepositoryPackController},
 * {@link com.korur.oba.apps.skills.repository.controller.RepositoryController},
 * {@link com.korur.oba.apps.skills.release.controller.PackRequiredController} and
 * {@link com.korur.oba.apps.skills.seed.service.SeedService}, which stores the pack list a root project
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
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such repository or pack, or deleted the pack
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_CFG_001 when a
     *         pack is listed twice or the composition breaks a rule, SKL_CFG_026 when a mount folder
     *         is malformed, below a delivered config folder, given twice, or inside or around another
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_CFG_003 when the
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
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_CFG_001 when a
     *         pack is listed twice, SKL_CFG_026 when a mount folder is malformed, below a delivered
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
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack or parent, or deleted it
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_CFG_037 when the
     *         parent is the pack itself or a pack below it; SKL_CFG_003 when a changed composition
     *         gives a path from two owners
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_CFG_031 when the
     *         new chain locks an item of the pack or a pack below it; SKL_CFG_001 when an override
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
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such pack, or deleted it
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_CFG_001 when a
     *         changed composition breaks a rule, such as a guardrail without a settings file
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_CFG_003 when a
     *         changed composition gives a path from two owners
     */
    PackRequiredResponse setPackRequired(User actor, UUID organizationId, UUID packId, PackRequiredRequest request);

    /**
     * Connects a new repository to the organization by its git remote, saves the packs the owner
     * chose for it, and builds its first release, in one transaction: a refusal at any step leaves
     * no repository, no pack row and no release behind.
     *
     * Steps:
     * 1. Read the packs chosen in the request, in request order, each with its folder or none.
     * 2. Find the packs of the first release: the organization's required packs plus the chosen ones.
     * 3. Lock those packs, in id order. Approving a pack version takes the same lock before it reads
     *    which repositories use the pack. Without it, an approval running at the same time would not
     *    see the new repository and would skip it, while this connect builds the first release from
     *    the pack's previous version: the new repository would keep a stale pack list.
     * 4. Refuse a chosen pack the organization does not have, has deleted, or that is listed twice.
     * 5. Refuse when no pack of the first release, nor a parent pack above one, has an approved
     *    version: a delivered checkout without a release would refuse every tool but the read-only ones.
     * 6. Create the repository and lock its releases.
     * 7. Check the folders of the chosen packs and save them as the repository's pack rows.
     * 8. Compose the packs, check the composition against the rules, then build and sign the first release.
     *
     * Example: the organization requires pack korur, and the owner chooses pack backend-java in folder
     * services/api.
     * - Step 3 locks korur and backend-java, in id order.
     * - Step 7 saves one row: backend-java in services/api at position 0. The required pack korur gets
     *   no row, because every repository of the organization gets it anyway.
     * - Step 8 writes release 1: korur at the repository root first, then backend-java in services/api.
     * - When neither korur nor backend-java, nor a parent pack of either, has an approved version,
     *   step 5 refuses with 409 SKL_CFG_038 and no repository is created.
     *
     * @param actor          the signed-in user, OWNER of the organization
     * @param organizationId the organization of the request
     * @param request        the remote, the optional display name and the optional chosen packs
     * @return the connected repository and its first release, never null
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException GEN_API_001 with
     *         remoteUrl when Skills does not accept the remote
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 with packId
     *         when a chosen pack is not one of the organization's packs, or is deleted
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_CFG_038 when no
     *         composed pack or ancestor of one has an approved version; SKL_VAL_019 with repositoryId
     *         and status when the organization already has a repository with this remote, ACTIVE or
     *         ARCHIVED; SKL_CFG_003 when the composition gives a path from two packs not on one chain
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_CFG_001 when a
     *         chosen pack is listed twice or the composition breaks a rule; SKL_CFG_026 with rootPath
     *         when a chosen folder is malformed, reserved, taken or overlaps another
     */
    RepositoryCreateResponse createRepository(User actor, UUID organizationId, RepositoryCreateRequest request);
}
