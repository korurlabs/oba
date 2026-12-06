package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Purpose:
 * Implements {@link ComplianceControlQueryService}: reads an organization's controls.
 *
 * Bigger picture:
 * All methods run within a read-only transaction and read only the controls of
 * the request's organization, through {@link ComplianceControlSpecification}, so one
 * organization never sees another's controls. The organization role is checked once
 * per request by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceControlQueryServiceImpl implements ComplianceControlQueryService {

    // Reads the controls that match the filters.
    private final ComplianceControlRepository controlRepository;

    // Maps the controls to the list rows and the single control to its detail.
    private final ComplianceControlMapper controlMapper;

    // Loads one control of the organization and answers a missing or foreign one with 404.
    private final ComplianceControlValidator controlValidator;

    // Turns the request's sortBy and sortDirection into a whitelisted sort.
    private final SortResolver sortResolver;

    /**
     * Purpose:
     * Lists the organization's controls that match the query, in the requested order.
     *
     * Bigger picture:
     * Backs the Controls page and the CLI control list. The filters come from
     * {@link ComplianceControlSpecification#filterBy}, which always scopes the query to
     * the organization, and the sort from the whitelisting {@link SortResolver}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional status and key filters, search and sort
     * @return the matching controls, as {@link ComplianceControlListResponse} rows
     */
    @Override
    public List<ComplianceControlListResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        List<ComplianceControl> controls = controlRepository.findAll(
                ComplianceControlSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return controlMapper.toListResponses(controls);
    }

    /**
     * Purpose:
     * Reads one control of the organization with its version and requirement IDs.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/controls/{controlId}, which an edit screen calls before
     * it shows the form. {@link ComplianceControlValidator#ensureControlExists} scopes the
     * read to the organization, and {@link #toDetailResponse} shapes the answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @return the control's {@link ComplianceControlDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    @Override
    public ComplianceControlDetailResponse getControl(UUID organizationId, UUID controlId) {
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        return toDetailResponse(control);
    }

    /**
     * Purpose:
     * Builds the detail of a control the caller already loaded and checked.
     *
     * Bigger picture:
     * The single place that shapes a {@link ComplianceControlDetailResponse}: {@link #getControl}
     * and every write of {@link ComplianceControlServiceImpl} answer through it.
     * {@link #sortedRequirementIds} and {@link #sortedAssetIds} read the IDs from the control's own
     * link sets inside the caller's transaction, and {@link ComplianceControlMapper#toDetailResponse}
     * copies them with the fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control, with its requirement and asset sets still loadable in this transaction
     * @return the control's {@link ComplianceControlDetailResponse}
     */
    @Override
    public ComplianceControlDetailResponse toDetailResponse(ComplianceControl control) {
        return controlMapper.toDetailResponse(control, sortedRequirementIds(control), sortedAssetIds(control));
    }

    /**
     * Purpose:
     * Lists the IDs of a control's linked requirements, sorted by their text form, for its
     * {@link ComplianceControlDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#requirementIds()} through
     * {@link ComplianceControlMapper#toDetailResponse}, so the edit screen reads the links in the
     * order it will compare them, after a read and after every write. The text order is the order
     * PostgreSQL gives UUIDs (Java's {@link UUID#compareTo} compares signed numbers and
     * differs), so a client that sorts the same way sees an unchanged set as an unchanged
     * list. A missing set reads as no links, so the answer is never null and a client can
     * always send it back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control, with its requirement set still loadable in this transaction
     * @return the requirement IDs, sorted; empty when the control serves none
     */
    private static List<UUID> sortedRequirementIds(ComplianceControl control) {
        List<UUID> requirementIds = new ArrayList<>();
        // A control built without its link set serves no requirement, so the answer is an empty list, never null.
        if (control.getRequirements() == null) {
            return requirementIds;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked
        // requirement's ID under its text, and the tree map keeps the texts sorted.
        for (ComplianceRequirement requirement : control.getRequirements()) {
            sorted.put(requirement.getId().toString(), requirement.getId());
        }
        requirementIds.addAll(sorted.values());
        return requirementIds;
    }

    /**
     * Purpose:
     * Lists the IDs of the assets a control protects, sorted by their text form, for its
     * {@link ComplianceControlDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#assetIds()} through
     * {@link ComplianceControlMapper#toDetailResponse}, the list an edit screen sends back as
     * {@link com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest#assetIds()}.
     * It uses the same text order as {@link #sortedRequirementIds}, the order PostgreSQL gives
     * UUIDs. A missing set reads as no links, so the answer is never null and a client can
     * always send it back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control, with its asset set still loadable in this transaction
     * @return the asset IDs, sorted; empty when the control protects none
     */
    private static List<UUID> sortedAssetIds(ComplianceControl control) {
        List<UUID> assetIds = new ArrayList<>();
        // A control built without its asset set protects no asset, so the answer is an empty list, never null.
        if (control.getAssets() == null) {
            return assetIds;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked asset's ID
        // under its text, and the tree map keeps the texts sorted.
        for (ComplianceAsset asset : control.getAssets()) {
            sorted.put(asset.getId().toString(), asset.getId());
        }
        assetIds.addAll(sorted.values());
        return assetIds;
    }
}
