package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Review of discovered assets: moves finds between NEW, IN_SCOPE, LINKED and IGNORED.
 */
public interface ComplianceAssetReviewService {

    /**
     * Reviews the selected discovered assets, all or nothing. IN_SCOPE hands out the next key to
     * an asset without one and needs owner role and C/I/A; LINKED needs a keyed, active parent of
     * the organization that is not linked itself; IGNORED needs a reason; NEW clears part-of, note
     * and reviewer. A key once handed out is kept. Linking or going back to NEW is refused while
     * risks link to an asset.
     *
     * @param user           the reviewing admin
     * @param organizationId the organization of the request
     * @param request        the selected assets and the review
     * @return the reviewed assets, by key then name
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException when an ID is not a
     *         discovered asset of the organization, or the parent is not an asset of it
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException when IN_SCOPE
     *         lacks owner role or C/I/A, or LINKED lacks a valid parent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException when risks link to
     *         an asset being linked or set back to NEW
     */
    List<ComplianceAssetResponse> reviewAssets(User user, UUID organizationId, ComplianceAssetReviewRequest request);
}
