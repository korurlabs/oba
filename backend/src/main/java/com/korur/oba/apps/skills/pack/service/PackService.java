package com.korur.oba.apps.skills.pack.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.pack.dto.request.PackCreateRequest;
import com.korur.oba.apps.skills.pack.dto.request.PackUpdateRequest;
import com.korur.oba.apps.skills.pack.dto.response.PackResponse;
import com.korur.oba.apps.skills.pack.entity.Pack;

/**
 * Writes the {@link Pack}s of an organization: creates, updates and deletes a pack, moves its
 * current-version pointer, and sets its required flag and its parent. A rename and a delete read
 * other domains, through their query services, to find out whether anything depends on the pack
 * yet; a delete and a child's creation take the pack's owner lock through
 * {@link com.korur.oba.apps.skills.release.service.ReleaseService}.
 *
 * Called by {@link com.korur.oba.apps.skills.pack.controller.PackController} to create, update and
 * delete a pack, by the seed domain to create the packs it imports, by the review domain when a
 * pack version is approved, and by {@link com.korur.oba.apps.skills.release.service.RepositoryPackService}
 * when an OWNER marks a pack required or moves it under another parent.
 */
public interface PackService {

    /**
     * Creates a pack without versions: a root pack, or a child pack of a parent of the same
     * organization that is not deleted. The parent changes later only through a reparent.
     *
     * @param actor          the OWNER creating it
     * @param organizationId the organization of the request
     * @param request        the name, the optional description and the optional parent
     * @return the created pack
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when
     *         the organization has no pack of the parent id, or deleted it
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_008 when
     *         the organization already has a pack of that name that is not deleted
     */
    PackResponse createPack(User actor, UUID organizationId, PackCreateRequest request);

    /**
     * Writes a pack's name and description as given; a null description removes it. The
     * description is free text and changes at any time. The name keys the namespace of a mounted
     * pack's files, seed imports and plan matching, so a new name is refused once the pack is
     * required, composed by a repository (itself or a pack below it), has a version that is not a
     * draft, has a draft that holds a file in its name's namespace, or has a plan filed under it.
     * The same name and description as now answer the pack without writing.
     *
     * @param actor          the OWNER updating it
     * @param organizationId the organization of the request
     * @param packId         the pack
     * @param request        the name and the description
     * @return the pack, with its mount folders
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when
     *         the organization has no such pack, or deleted it
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_035 when
     *         the name changes and the pack is in use, naming the condition; KAY_CFG_008 when the
     *         organization already has a pack of the new name
     */
    PackResponse updatePack(User actor, UUID organizationId, UUID packId, PackUpdateRequest request);

    /**
     * Points a pack at the version it now delivers.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param versionId      the newly approved version of that pack
     * @return the updated pack
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when
     *         the organization has no such pack
     */
    Pack setCurrentVersion(UUID organizationId, UUID packId, UUID versionId);

    /**
     * Sets whether every repository of the organization composes a pack. It writes the flag only;
     * the caller validates and releases the compositions the flag changes.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param required       true to compose the pack into every repository
     * @return the updated pack
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when
     *         the organization has no such pack, or deleted it
     */
    Pack setRequired(UUID organizationId, UUID packId, boolean required);

    /**
     * Moves a pack under another parent, or to the root. It writes the parent only and flushes it;
     * the caller checks the new parent and the cycle rule, then validates and releases the
     * compositions the move changes, in the same transaction.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @param parentPackId   the new parent; null for a root pack
     * @return the updated pack
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when
     *         the organization has no such pack, or deleted it
     */
    Pack setParent(UUID organizationId, UUID packId, UUID parentPackId);

    /**
     * Deletes a pack that nothing uses any more. The pack is kept with its versions, their reviews
     * and the releases that delivered them, as history: it is marked deleted, leaves the pack list,
     * frees its name and refuses every later change. A delete is refused while the pack is
     * required, while it has a child pack that is not deleted, or while a repository composes it.
     *
     * @param actor          the OWNER deleting it
     * @param organizationId the organization of the request
     * @param packId         the pack
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when
     *         the organization has no such pack, or deleted it already
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_CFG_036 when
     *         the pack is still used; errorValues names the condition (REQUIRED, CHILD_PACKS or
     *         COMPOSED) and the blockers by name: the pack, its child packs or the repositories
     */
    void deletePack(User actor, UUID organizationId, UUID packId);
}
