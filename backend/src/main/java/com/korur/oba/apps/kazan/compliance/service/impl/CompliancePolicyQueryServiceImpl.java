package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.CompliancePolicyServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceUserLookup;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.specification.CompliancePolicySpecification;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link CompliancePolicyQueryService}: the reads of an organization's policy
 * register.
 *
 * Bigger picture:
 * A list row carries neither text nor controls, so a list is one policy query and one
 * user query whatever its length. The detail reads the controls of its one policy. The
 * review-due filter needs today, taken from the injected clock in UTC, so the answer
 * does not depend on the zone of the machine that runs it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompliancePolicyQueryServiceImpl implements CompliancePolicyQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePolicyQueryServiceImpl.class);

    // Reads the organization's policies.
    private final CompliancePolicyRepository policyRepository;

    // Builds the policy responses.
    private final CompliancePolicyMapper policyMapper;

    // Refuses a single read of a policy the organization does not have, with the register's one 404.
    private final CompliancePolicyValidator policyValidator;

    // Loads the creators and last editors of the policies in one call.
    private final ComplianceUserLookup userLookup;

    // Turns the sortBy and direction of the request into a Spring sort.
    private final SortResolver sortResolver;

    // Gives today in UTC for the review-due filter.
    private final Clock clock;

    // Records each read, so a slow or surprising answer can be traced to its request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the organization's policies that match the filters, in the requested order,
     * without their text.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/policies, for the register and for the policies of one
     * control. Not paged, since a register holds tens of policies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query the optional filters and the sort
     * @return the matching policies
     */
    @Override
    public List<CompliancePolicyListResponse> listPolicies(UUID organizationId, CompliancePolicyQueryRequest query) {
        // Record which organization asks for its register, so a slow or surprising list can be traced to its request.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICIES_LISTING, organizationId);
        // A review is due on a calendar day, so today is taken in UTC from the clock, never from the host's zone.
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        // Read the organization's policies that match the filters, in the order the register asked for.
        List<CompliancePolicy> matchingPolicies = policyRepository.findAll(
                CompliancePolicySpecification.filterBy(organizationId, query, today), sortResolver.toSort(query));
        // Put together each row with the name of the member who last saved it.
        List<CompliancePolicyListResponse> policyList = buildPolicyList(matchingPolicies);
        // Record how many policies the register shows, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICIES_LISTED, organizationId, policyList.size());
        return policyList;
    }

    /**
     * Purpose:
     * Reads one live policy of the organization with its text, controls, users and version.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/policies/{policyId}. The lookup is scoped by organization
     * and leaves deleted policies out, so another organization's policy and a deleted one
     * both read as missing, through {@link CompliancePolicyValidator#ensurePolicyExists},
     * the same check every policy write uses.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param policyId the policy
     * @return the policy's {@link CompliancePolicyDetailResponse}
     * @throws NotFoundException if the organization has no live policy with the ID
     */
    @Override
    public CompliancePolicyDetailResponse getPolicy(UUID organizationId, UUID policyId) {
        // Record which policy is asked for and where.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_READING, policyId, organizationId);
        // Load the live policy of this organization; a deleted or foreign policy is answered as missing.
        CompliancePolicy policy = policyValidator.ensurePolicyExists(organizationId, policyId);
        // Answer with the same detail a write of the policy returns.
        CompliancePolicyDetailResponse policyDetail = toDetailResponse(organizationId, policy);
        // Record that the policy was read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_READ, policyId, organizationId);
        return policyDetail;
    }

    /**
     * Purpose:
     * Builds the detail response of a policy with its controls, users and version.
     *
     * Bigger picture:
     * Used by the single read and by every policy write, so both answer with the same
     * values. The controls are shown by control number, and their IDs are sorted by text
     * for the edit screen to send back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param policy the policy
     * @return the detail response
     */
    @Override
    public CompliancePolicyDetailResponse toDetailResponse(UUID organizationId, CompliancePolicy policy) {
        // Record which policy's detail is built.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_DETAIL_BUILDING, policy.getId(), organizationId);
        // Show the controls the policy backs in control number order, as every control list of the register does.
        List<ComplianceControl> controlsInNumberOrder = selectControlsInNumberOrder(policy.getControls());
        // The edit screen sends the control IDs back, so they come in the order the database sorts UUIDs.
        List<UUID> controlsInTheOrderTheDatabaseSorts = listControlsInTheOrderTheDatabaseSorts(policy.getControls());
        // Load the members who created and last saved the policy in one call.
        Map<UUID, User> creatorAndEditor = userLookup.usersByIds(findCreatorAndEditor(policy));
        // Put together the detail from the policy, its users and its controls.
        CompliancePolicyDetailResponse policyDetail = policyMapper.toDetailResponse(policy,
                creatorAndEditor.get(policy.getCreatedById()), creatorAndEditor.get(policy.getUpdatedById()),
                controlsInNumberOrder, controlsInTheOrderTheDatabaseSorts);
        // Record how many controls the policy backs.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, POLICY_DETAIL_BUILT, policy.getId(), organizationId,
                policyDetail.controlIds().size());
        return policyDetail;
    }

    /**
     * Purpose:
     * Builds the list rows of these policies, in their order, each with its last editor.
     *
     * Bigger picture:
     * The editors of all rows are loaded in one call, so the list does not query once per
     * policy. No policies means no user query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policies the policies, in the order of the answer
     * @return one row per policy
     */
    private List<CompliancePolicyListResponse> buildPolicyList(List<CompliancePolicy> policies) {
        List<CompliancePolicyListResponse> policyList = new ArrayList<>();
        // No policies means nothing to show, so no user query runs for nothing.
        if (policies.isEmpty()) {
            return policyList;
        }
        Map<UUID, User> editors = userLookup.usersByIds(findEditorsOfThePolicies(policies));
        // Describe every policy in the order of the input, each with the member who last saved it.
        for (CompliancePolicy policy : policies) {
            policyList.add(policyMapper.toListResponse(policy, editors.get(policy.getUpdatedById())));
        }
        return policyList;
    }

    /**
     * Purpose:
     * Collects the IDs of the members who last saved these policies.
     *
     * Bigger picture:
     * Feeds the one user query of a list; a null ID of a deleted member is passed on and
     * skipped by the user lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policies the listed policies
     * @return the editor IDs, one per policy
     */
    private static List<UUID> findEditorsOfThePolicies(List<CompliancePolicy> policies) {
        List<UUID> editors = new ArrayList<>();
        // Note the last editor of every listed policy.
        for (CompliancePolicy policy : policies) {
            editors.add(policy.getUpdatedById());
        }
        return editors;
    }

    /**
     * Purpose:
     * Collects the IDs of the members who created and last saved the policy.
     *
     * Bigger picture:
     * Feeds the one user query of a detail. Either ID is null once its member is deleted;
     * the list accepts that null and the user lookup skips it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policy the policy
     * @return the creator's and the editor's ID, either possibly null
     */
    private static List<UUID> findCreatorAndEditor(CompliancePolicy policy) {
        List<UUID> creatorAndEditor = new ArrayList<>();
        creatorAndEditor.add(policy.getCreatedById());
        creatorAndEditor.add(policy.getUpdatedById());
        return creatorAndEditor;
    }

    /**
     * Purpose:
     * Orders the controls a policy backs by control number.
     *
     * Bigger picture:
     * The policy holds its controls in an unordered set; the number is unique within the
     * organization, so it gives one stable order, KCTL-9 before KCTL-10.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls of the policy
     * @return the same controls, by control number
     */
    private static List<ComplianceControl> selectControlsInNumberOrder(Collection<ComplianceControl> controls) {
        Map<Integer, ComplianceControl> controlsByNumber = new TreeMap<>();
        // File each control under its number; the tree map keeps the numbers sorted.
        for (ComplianceControl control : controls) {
            controlsByNumber.put(control.getNumber(), control);
        }
        return new ArrayList<>(controlsByNumber.values());
    }

    /**
     * Purpose:
     * Lists the IDs of the controls a policy backs, sorted by their text form.
     *
     * Bigger picture:
     * Fills {@link CompliancePolicyDetailResponse#controlIds()}, the list an edit screen
     * sends back with its next update. The text order is the order PostgreSQL gives UUIDs
     * (Java's {@link UUID#compareTo} compares signed numbers and differs), so a client that
     * sorts the same way sees an unchanged set as an unchanged list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controls the controls of the policy
     * @return the control IDs, sorted; empty when the policy backs none
     */
    private static List<UUID> listControlsInTheOrderTheDatabaseSorts(Collection<ComplianceControl> controls) {
        Map<String, UUID> controlsByText = new TreeMap<>();
        // File each control under the text of its ID; the tree map keeps the texts sorted.
        for (ComplianceControl control : controls) {
            controlsByText.put(control.getId().toString(), control.getId());
        }
        return new ArrayList<>(controlsByText.values());
    }
}
