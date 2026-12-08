package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetListResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reviews discovered assets: moves finds between NEW, IN_SCOPE, LINKED and IGNORED.
 *
 * Bigger picture:
 * A find waits as NEW until a human decides whether it belongs to the inventory. Only IN_SCOPE finds and hand-made
 * assets carry keys, risks and controls, so the review is the gate between discovery and the risk register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceAssetReviewService {

    /**
     * Purpose:
     * Reviews the selected discovered assets, all or nothing. IN_SCOPE hands out the next key to an asset without
     * one and needs owner role and C/I/A; LINKED needs a keyed, active parent of the organization that is not linked
     * itself; IGNORED needs a reason; NEW clears part-of, note and reviewer. A key once handed out is kept.
     *
     * Bigger picture:
     * Linking, ignoring or going back to NEW takes an asset out of the inventory, so it is refused while risks link
     * to the asset; the user moves those risks first. Each selected asset carries the version the reviewer read, so
     * a find changed since is refused instead of overwritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user the reviewing admin
     * @param organizationId the organization of the request
     * @param request the selected assets with their versions and the review
     * @return the reviewed assets as list rows with their new versions, by number
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if an ID is not a discovered asset
     *         of the organization, or the parent is not an asset of it
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if IN_SCOPE lacks owner role or
     *         C/I/A, LINKED lacks a valid parent, or IGNORED lacks a reason
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if an asset changed since the
     *         reviewer read it, or risks link to an asset being linked, ignored or set back to NEW
     */
    List<ComplianceAssetListResponse> reviewAssets(User user, UUID organizationId, ComplianceAssetReviewUpdateRequest request);
}
